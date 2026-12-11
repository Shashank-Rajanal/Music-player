# Music Playlist Manager

A Java music playlist application with a browser dashboard, a manually implemented Doubly Linked List, and JLayer for MP3 playback.

## Features
- Add songs
- Delete songs
- Display playlist
- Search songs
- Play MP3 music
- Stop music
- Multithreaded playback
- Streaming-style browser dashboard with quick picks and a persistent player bar
- Player controls for pause/resume, previous/next, shuffle, repeat, and seeking
- Playlist and local song library management

## Technologies
- Java 21
- Doubly Linked List
- Multithreading
- JLayer 1.0.1

## Project Structure
```text
Music Playlist Manager/
├── lib/
│   └── jlayer-1.0.1.jar
├── songs/
├── Main.java
├── Song.java
├── Playlist.java
└── MusicPlayer.java
```

## Run the dashboard

Open a terminal in this project folder in VS Code, then compile:

```powershell
javac --add-modules jdk.httpserver -cp ".;lib\jlayer-1.0.1.jar" Main.java Song.java Playlist.java MusicPlayer.java
```

Start the application:

```powershell
java --add-modules jdk.httpserver -cp ".;lib\jlayer-1.0.1.jar" Main
```

The dashboard opens at `http://localhost:8000`. If it does not open automatically, visit that address in your browser. Keep the terminal running while you use the dashboard; press `Ctrl+C` there to stop the server.

In VS Code, you can also open `Main.java` and choose **Run Music Playlist Manager dashboard** from the Run and Debug panel.

The dashboard lists files from `songs`, lets you add them to your playlist, and supports searching, removing, playing, pausing, skipping, shuffling, repeating, seeking, and stopping tracks. Use **Choose files** or drop files from File Explorer to upload one or more `.mp3` or `.mpeg` files; each file can be up to 50 MB. Uploads are copied into `songs` and added to the playlist. Existing files are never overwritten. Playlist changes are kept in memory for the current run.

To use the original terminal menu instead, run `java --add-modules jdk.httpserver -cp ".;lib\jlayer-1.0.1.jar" Main --console`.