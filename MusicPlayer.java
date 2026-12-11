import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Random;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Header;
import javazoom.jl.player.advanced.AdvancedPlayer;

public class MusicPlayer {

    private final Random random = new Random();
    private AdvancedPlayer currentPlayer;
    private int playbackId;
    private String currentTrack;
    private int currentFrame;
    private int durationFrames;
    private double frameDurationMs;
    private boolean playing;
    private boolean paused;
    private boolean shuffle;
    private boolean repeat;

    public synchronized void play(String filePath) {
        invalidateCurrentPlayback();
        currentTrack = filePath;
        currentFrame = 0;
        durationFrames = 0;
        frameDurationMs = 0;
        paused = false;
        playing = true;
        startPlayback(filePath, 0, playbackId);
    }

    public synchronized boolean togglePause() {
        if (currentTrack == null) {
            return false;
        }

        if (playing) {
            playbackId++;
            playing = false;
            paused = true;
            closeCurrentPlayer();
        } else if (paused) {
            playbackId++;
            paused = false;
            playing = true;
            startPlayback(currentTrack, currentFrame, playbackId);
        }

        return playing;
    }

    public synchronized void stop() {
        invalidateCurrentPlayback();
        currentTrack = null;
        currentFrame = 0;
        durationFrames = 0;
        frameDurationMs = 0;
        playing = false;
        paused = false;
    }

    public synchronized void seekTo(long positionMs) {
        if (currentTrack == null || durationFrames == 0 || frameDurationMs <= 0) {
            return;
        }

        long boundedPosition = Math.max(0, Math.min(positionMs, getDurationMs()));
        int targetFrame = (int) Math.round(boundedPosition / frameDurationMs);
        currentFrame = Math.max(0, Math.min(targetFrame, durationFrames - 1));

        if (playing) {
            String track = currentTrack;
            playbackId++;
            closeCurrentPlayer();
            startPlayback(track, currentFrame, playbackId);
        }
    }

    public synchronized void skip(List<Song> songs, int direction) {
        if (songs.isEmpty()) {
            stop();
            return;
        }

        int currentIndex = -1;
        for (int i = 0; i < songs.size(); i++) {
            if (songs.get(i).filePath.equals(currentTrack)) {
                currentIndex = i;
                break;
            }
        }

        int nextIndex;
        if (shuffle && songs.size() > 1) {
            if (currentIndex < 0) {
                nextIndex = random.nextInt(songs.size());
            } else {
                nextIndex = random.nextInt(songs.size() - 1);
                if (nextIndex >= currentIndex) {
                    nextIndex++;
                }
            }
        } else if (currentIndex < 0) {
            nextIndex = direction > 0 ? 0 : songs.size() - 1;
        } else {
            nextIndex = currentIndex + direction;
            if (nextIndex < 0 || nextIndex >= songs.size()) {
                if (!repeat) {
                    stop();
                    return;
                }
                nextIndex = (nextIndex + songs.size()) % songs.size();
            }
        }

        play(songs.get(nextIndex).filePath);
    }

    public synchronized boolean toggleShuffle() {
        shuffle = !shuffle;
        return shuffle;
    }

    public synchronized boolean toggleRepeat() {
        repeat = !repeat;
        return repeat;
    }

    public synchronized PlaybackStatus getStatus() {
        long durationMs = getDurationMs();
        long currentTimeMs = frameDurationMs <= 0
            ? 0
            : Math.min(Math.round(currentFrame * frameDurationMs), durationMs);

        return new PlaybackStatus(
            currentTrack,
            playing,
            paused,
            currentTimeMs,
            durationMs,
            shuffle,
            repeat
        );
    }

    private void startPlayback(String filePath, int startFrame, int currentId) {
        Thread playbackThread = new Thread(
            () -> runPlayback(filePath, startFrame, currentId),
            "music-playback"
        );
        playbackThread.setDaemon(true);
        playbackThread.start();
    }

    private void runPlayback(String filePath, int startFrame, int currentId) {
        try {
            FrameSummary summary = scanFrames(filePath);

            synchronized (this) {
                if (currentId != playbackId) {
                    return;
                }
                durationFrames = summary.frameCount;
                frameDurationMs = summary.frameDurationMs;
                currentFrame = Math.min(startFrame, Math.max(0, durationFrames - 1));
            }

            try (FileInputStream input = new FileInputStream(filePath)) {
                TrackingPlayer player = new TrackingPlayer(input, currentId);

                synchronized (this) {
                    if (currentId != playbackId) {
                        player.close();
                        return;
                    }
                    currentPlayer = player;
                }

                player.play(startFrame, Integer.MAX_VALUE);
            }

            synchronized (this) {
                if (currentId != playbackId) {
                    return;
                }

                currentPlayer = null;
                playing = false;
                if (repeat && durationFrames > 0 &&
                    currentFrame >= durationFrames - 1) {
                    currentFrame = 0;
                    playing = true;
                    playbackId++;
                    startPlayback(currentTrack, 0, playbackId);
                } else {
                    currentTrack = null;
                    currentFrame = 0;
                }
            }
        } catch (Exception e) {
            System.err.println("Playback error: " + e.getMessage());
            synchronized (this) {
                if (currentId == playbackId) {
                    currentPlayer = null;
                    currentTrack = null;
                    currentFrame = 0;
                    durationFrames = 0;
                    frameDurationMs = 0;
                    playing = false;
                    paused = false;
                }
            }
        }
    }

    private FrameSummary scanFrames(String filePath) throws IOException,
        javazoom.jl.decoder.JavaLayerException {
        try (FileInputStream input = new FileInputStream(filePath)) {
            Bitstream bitstream = new Bitstream(input);
            int frameCount = 0;
            double totalFrameDurationMs = 0;

            try {
                Header header;
                while ((header = bitstream.readFrame()) != null) {
                    totalFrameDurationMs += header.ms_per_frame();
                    frameCount++;
                    bitstream.closeFrame();
                }
            } finally {
                bitstream.close();
            }

            double averageFrameDurationMs = frameCount == 0
                ? 0
                : totalFrameDurationMs / frameCount;
            return new FrameSummary(frameCount, averageFrameDurationMs);
        }
    }

    private synchronized void updateFrame(int currentId, int frame) {
        if (currentId == playbackId) {
            currentFrame = frame;
        }
    }

    private long getDurationMs() {
        return Math.round(durationFrames * frameDurationMs);
    }

    private void invalidateCurrentPlayback() {
        playbackId++;
        playing = false;
        paused = false;
        closeCurrentPlayer();
    }

    private void closeCurrentPlayer() {
        if (currentPlayer != null) {
            currentPlayer.close();
            currentPlayer = null;
        }
    }

    public static final class PlaybackStatus {
        public final String filePath;
        public final boolean playing;
        public final boolean paused;
        public final long currentTimeMs;
        public final long durationMs;
        public final boolean shuffle;
        public final boolean repeat;

        private PlaybackStatus(
            String filePath,
            boolean playing,
            boolean paused,
            long currentTimeMs,
            long durationMs,
            boolean shuffle,
            boolean repeat
        ) {
            this.filePath = filePath;
            this.playing = playing;
            this.paused = paused;
            this.currentTimeMs = currentTimeMs;
            this.durationMs = durationMs;
            this.shuffle = shuffle;
            this.repeat = repeat;
        }
    }

    private static final class FrameSummary {
        private final int frameCount;
        private final double frameDurationMs;

        private FrameSummary(int frameCount, double frameDurationMs) {
            this.frameCount = frameCount;
            this.frameDurationMs = frameDurationMs;
        }
    }

    private final class TrackingPlayer extends AdvancedPlayer {
        private final int playbackId;
        private int frame;

        private TrackingPlayer(FileInputStream input, int playbackId)
            throws javazoom.jl.decoder.JavaLayerException {
            super(input);
            this.playbackId = playbackId;
        }

        @Override
        protected boolean decodeFrame() throws javazoom.jl.decoder.JavaLayerException {
            boolean decoded = super.decodeFrame();
            if (decoded) {
                updateFrame(playbackId, ++frame);
            }
            return decoded;
        }

        @Override
        protected boolean skipFrame() throws javazoom.jl.decoder.JavaLayerException {
            boolean skipped = super.skipFrame();
            if (skipped) {
                updateFrame(playbackId, ++frame);
            }
            return skipped;
        }
    }
}
