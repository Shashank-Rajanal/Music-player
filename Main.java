import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;

public class Main {

    private static final int PORT = 8000;
    private static final int MAX_UPLOAD_BYTES = 50 * 1024 * 1024;

    public static void main(String[] args) throws IOException {
        if (args.length > 0 && args[0].equalsIgnoreCase("--console")) {
            runConsole();
            return;
        }

        Playlist playlist = new Playlist();
        MusicPlayer musicPlayer = new MusicPlayer();
        HttpServer server = HttpServer.create(
            new InetSocketAddress("127.0.0.1", PORT),
            0
        );

        server.createContext("/", exchange ->
            handleRequest(exchange, playlist, musicPlayer)
        );
        server.start();

        String dashboardUrl = "http://localhost:" + PORT;
        System.out.println("Music Playlist Manager dashboard: " + dashboardUrl);

        if (Desktop.isDesktopSupported()) {
            try {
                Desktop.getDesktop().browse(URI.create(dashboardUrl));
            } catch (IOException e) {
                System.err.println("Could not open the browser: " + e.getMessage());
            }
        }
    }

    private static void runConsole() {
        Scanner scanner = new Scanner(System.in);
        Playlist playlist = new Playlist();
        MusicPlayer musicPlayer = new MusicPlayer();
        int choice = 0;

        do {
            System.out.println("\n================================");
            System.out.println("     MUSIC PLAYLIST MANAGER");
            System.out.println("================================");
            System.out.println("1. Add Song");
            System.out.println("2. Delete Song");
            System.out.println("3. Display Playlist");
            System.out.println("4. Search Song");
            System.out.println("5. Play Song");
            System.out.println("6. Stop Music");
            System.out.println("7. Exit");
            System.out.print("Enter your choice: ");

            if (!scanner.hasNextInt()) {
                System.out.println("Please enter a number from 1 to 7.");
                scanner.nextLine();
                continue;
            }

            choice = scanner.nextInt();
            scanner.nextLine();

            switch (choice) {
                case 1:
                    System.out.print("Enter song title: ");
                    String title = scanner.nextLine();
                    System.out.print("Enter MP3 file path: ");
                    String path = scanner.nextLine();
                    playlist.addSong(title, path);
                    break;
                case 2:
                    System.out.print("Enter song title to delete: ");
                    playlist.deleteSong(scanner.nextLine());
                    break;
                case 3:
                    playlist.displayPlaylist();
                    break;
                case 4:
                    System.out.print("Enter song title to search: ");
                    Song found = playlist.searchSong(scanner.nextLine());
                    System.out.println(found == null
                        ? "Song not found!"
                        : "Song found: " + found.title);
                    break;
                case 5:
                    System.out.print("Enter song title to play: ");
                    Song song = playlist.searchSong(scanner.nextLine());
                    if (song == null) {
                        System.out.println("Song not found!");
                    } else {
                        musicPlayer.play(song.filePath);
                    }
                    break;
                case 6:
                    musicPlayer.stop();
                    break;
                case 7:
                    musicPlayer.stop();
                    System.out.println(
                        "Thank you for using Music Playlist Manager!"
                    );
                    break;
                default:
                    System.out.println("Invalid choice!");
            }
        } while (choice != 7);

        scanner.close();
    }

    private static void handleRequest(
        HttpExchange exchange,
        Playlist playlist,
        MusicPlayer musicPlayer
    ) throws IOException {
        try {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();

            if (path.equals("/") || path.equals("/dashboard.html")) {
                if (!method.equals("GET")) {
                    sendError(exchange, 405, "Method not allowed");
                    return;
                }

                byte[] page = Files.readAllBytes(Paths.get("dashboard.html"));
                exchange.getResponseHeaders().set(
                    "Content-Type",
                    "text/html; charset=utf-8"
                );
                exchange.sendResponseHeaders(200, page.length);
                exchange.getResponseBody().write(page);
                exchange.close();
                return;
            }

            if (!path.startsWith("/api/")) {
                sendError(exchange, 404, "Not found");
                return;
            }

            if (!method.equals("GET") && !isLocalDashboardRequest(exchange)) {
                sendError(exchange, 403, "Request did not originate from this dashboard");
                return;
            }

            if (path.equals("/api/songs") && method.equals("GET")) {
                sendSongs(exchange, playlist.getSongs());
            } else if (path.equals("/api/songs") && method.equals("POST")) {
                Map<String, String> form = readForm(exchange);
                String title = form.get("title");
                String filePath = form.get("filePath");

                if (isBlank(title) || isBlank(filePath)) {
                    sendError(exchange, 400, "A song title and file path are required");
                    return;
                }

                playlist.addSong(title.trim(), filePath.trim());
                sendJson(exchange, 201, "{\"ok\":true}");
            } else if (path.equals("/api/songs") && method.equals("DELETE")) {
                String title = queryParameters(exchange).get("title");

                if (isBlank(title)) {
                    sendError(exchange, 400, "A song title is required");
                    return;
                }

                if (playlist.deleteSong(title)) {
                    sendJson(exchange, 200, "{\"ok\":true}");
                } else {
                    sendError(exchange, 404, "Song not found");
                }
            } else if (path.equals("/api/library") && method.equals("GET")) {
                sendLibrary(exchange);
            } else if (path.equals("/api/library") && method.equals("POST")) {
                uploadSong(exchange, playlist);
            } else if (path.equals("/api/play") && method.equals("POST")) {
                String title = readForm(exchange).get("title");
                Song song = isBlank(title) ? null : playlist.searchSong(title);

                if (song == null) {
                    sendError(exchange, 404, "Song not found in the playlist");
                    return;
                }

                musicPlayer.play(song.filePath);
                sendJson(exchange, 200, "{\"ok\":true}");
            } else if (path.equals("/api/pause") && method.equals("POST")) {
                if (musicPlayer.getStatus().filePath == null) {
                    sendError(exchange, 409, "There is no track to pause or resume");
                    return;
                }

                musicPlayer.togglePause();
                sendJson(exchange, 200, playbackStatusJson(musicPlayer.getStatus()));
            } else if (path.equals("/api/next") && method.equals("POST")) {
                if (playlist.getSongs().isEmpty()) {
                    sendError(exchange, 404, "Your playlist is empty");
                    return;
                }

                musicPlayer.skip(playlist.getSongs(), 1);
                sendJson(exchange, 200, playbackStatusJson(musicPlayer.getStatus()));
            } else if (path.equals("/api/previous") && method.equals("POST")) {
                if (playlist.getSongs().isEmpty()) {
                    sendError(exchange, 404, "Your playlist is empty");
                    return;
                }

                musicPlayer.skip(playlist.getSongs(), -1);
                sendJson(exchange, 200, playbackStatusJson(musicPlayer.getStatus()));
            } else if (path.equals("/api/seek") && method.equals("POST")) {
                String position = readForm(exchange).get("positionMs");
                if (isBlank(position)) {
                    sendError(exchange, 400, "A playback position is required");
                    return;
                }

                musicPlayer.seekTo(Long.parseLong(position));
                sendJson(exchange, 200, playbackStatusJson(musicPlayer.getStatus()));
            } else if (path.equals("/api/modes") && method.equals("POST")) {
                String mode = readForm(exchange).get("mode");
                if ("shuffle".equals(mode)) {
                    musicPlayer.toggleShuffle();
                } else if ("repeat".equals(mode)) {
                    musicPlayer.toggleRepeat();
                } else {
                    sendError(exchange, 400, "Choose shuffle or repeat");
                    return;
                }

                sendJson(exchange, 200, playbackStatusJson(musicPlayer.getStatus()));
            } else if (path.equals("/api/stop") && method.equals("POST")) {
                musicPlayer.stop();
                sendJson(exchange, 200, playbackStatusJson(musicPlayer.getStatus()));
            } else if (path.equals("/api/status") && method.equals("GET")) {
                sendJson(exchange, 200, playbackStatusJson(musicPlayer.getStatus()));
            } else {
                sendError(exchange, 404, "Not found");
            }
        } catch (IOException e) {
            System.err.println("Dashboard request failed: " + e.getMessage());
            sendError(exchange, 500, "Dashboard request failed");
        } catch (RuntimeException e) {
            System.err.println("Dashboard request failed: " + e.getMessage());
            sendError(exchange, 400, "Invalid request");
        }
    }

    private static boolean isLocalDashboardRequest(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        String requestedWith = exchange.getRequestHeaders().getFirst("X-Requested-With");
        boolean localOrigin = "http://localhost:8000".equals(origin) ||
            "http://127.0.0.1:8000".equals(origin);
        return localOrigin &&
            "XMLHttpRequest".equals(requestedWith);
    }

    private static String playbackStatusJson(MusicPlayer.PlaybackStatus status) {
        return "{\"filePath\":" +
            (status.filePath == null ? "null" : jsonString(status.filePath)) +
            ",\"playing\":" + status.playing +
            ",\"paused\":" + status.paused +
            ",\"currentTimeMs\":" + status.currentTimeMs +
            ",\"durationMs\":" + status.durationMs +
            ",\"shuffle\":" + status.shuffle +
            ",\"repeat\":" + status.repeat + "}";
    }

    private static void sendSongs(HttpExchange exchange, List<Song> songs)
        throws IOException {
        List<String> entries = new ArrayList<>();

        for (Song song : songs) {
            entries.add(
                "{\"title\":" + jsonString(song.title) +
                    ",\"filePath\":" + jsonString(song.filePath) + "}"
            );
        }

        sendJson(exchange, 200, "[" + String.join(",", entries) + "]");
    }

    private static void sendLibrary(HttpExchange exchange) throws IOException {
        Path songsDirectory = Paths.get("songs").toAbsolutePath().normalize();
        List<String> entries = new ArrayList<>();

        if (Files.isDirectory(songsDirectory)) {
            try (java.util.stream.Stream<Path> files = Files.list(songsDirectory)) {
                files.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(path ->
                        path.getFileName().toString().toLowerCase()
                    ))
                    .forEach(path -> {
                        String filename = path.getFileName().toString();
                        int extension = filename.lastIndexOf('.');
                        String title = extension > 0
                            ? filename.substring(0, extension)
                            : filename;
                        String relativePath = "songs\\" + filename;
                        entries.add(
                            "{\"title\":" + jsonString(title) +
                                ",\"filePath\":" + jsonString(relativePath) + "}"
                        );
                    });
            }
        }

        sendJson(exchange, 200, "[" + String.join(",", entries) + "]");
    }

    private static void uploadSong(HttpExchange exchange, Playlist playlist)
        throws IOException {
        String filename = queryParameters(exchange).get("filename");

        if (isBlank(filename) ||
            filename.contains("/") ||
            filename.contains("\\") ||
            filename.indexOf('\0') >= 0) {
            sendError(exchange, 400, "Choose a valid MP3 filename");
            return;
        }

        String lowerCaseFilename = filename.toLowerCase(Locale.ROOT);
        if (!lowerCaseFilename.endsWith(".mp3") &&
            !lowerCaseFilename.endsWith(".mpeg")) {
            sendError(exchange, 415, "Only MP3 audio files are supported");
            return;
        }

        String contentLength = exchange.getRequestHeaders().getFirst("Content-Length");
        if (contentLength != null &&
            Long.parseLong(contentLength) > MAX_UPLOAD_BYTES) {
            sendError(exchange, 413, "The file must be 50 MB or smaller");
            return;
        }

        byte[] content = exchange.getRequestBody().readNBytes(MAX_UPLOAD_BYTES + 1);
        if (content.length == 0) {
            sendError(exchange, 400, "The selected file is empty");
            return;
        }
        if (content.length > MAX_UPLOAD_BYTES) {
            sendError(exchange, 413, "The file must be 50 MB or smaller");
            return;
        }

        Path songsDirectory = Paths.get("songs").toAbsolutePath().normalize();
        Files.createDirectories(songsDirectory);
        Path destination = songsDirectory.resolve(filename).normalize();

        if (!songsDirectory.equals(destination.getParent())) {
            sendError(exchange, 400, "Choose a filename without a folder path");
            return;
        }

        try {
            Files.write(
                destination,
                content,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
            );
        } catch (FileAlreadyExistsException e) {
            sendError(exchange, 409, "A file with that name already exists in songs");
            return;
        }

        String title = filename.substring(0, filename.lastIndexOf('.'));
        String relativePath = "songs\\" + filename;
        playlist.addSong(title, relativePath);
        sendJson(exchange, 201, "{\"ok\":true}");
    }

    private static Map<String, String> readForm(HttpExchange exchange)
        throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        return parseParameters(new String(body, StandardCharsets.UTF_8));
    }

    private static Map<String, String> queryParameters(HttpExchange exchange)
        throws IOException {
        return parseParameters(exchange.getRequestURI().getRawQuery());
    }

    private static Map<String, String> parseParameters(String encoded) {
        Map<String, String> parameters = new HashMap<>();

        if (encoded == null || encoded.isEmpty()) {
            return parameters;
        }

        for (String pair : encoded.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length == 2
                ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8)
                : "";
            parameters.put(key, value);
        }

        return parameters;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String jsonString(String value) {
        StringBuilder json = new StringBuilder("\"");

        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);

            switch (character) {
                case '"':
                    json.append("\\\"");
                    break;
                case '\\':
                    json.append("\\\\");
                    break;
                case '\b':
                    json.append("\\b");
                    break;
                case '\f':
                    json.append("\\f");
                    break;
                case '\n':
                    json.append("\\n");
                    break;
                case '\r':
                    json.append("\\r");
                    break;
                case '\t':
                    json.append("\\t");
                    break;
                default:
                    if (character < 0x20) {
                        json.append(String.format("\\u%04x", (int) character));
                    } else {
                        json.append(character);
                    }
            }
        }

        return json.append('"').toString();
    }

    private static void sendError(
        HttpExchange exchange,
        int status,
        String message
    ) throws IOException {
        sendJson(exchange, status, "{\"error\":" + jsonString(message) + "}");
    }

    private static void sendJson(
        HttpExchange exchange,
        int status,
        String body
    ) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set(
            "Content-Type",
            "application/json; charset=utf-8"
        );
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
