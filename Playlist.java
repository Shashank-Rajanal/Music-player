import java.util.ArrayList;
import java.util.List;

public class Playlist {

    Song head;
    Song tail;

    public synchronized void addSong(String title, String filePath) {

        Song newSong = new Song(title, filePath);

        if (head == null) {
            head = tail = newSong;
        } else {
            tail.next = newSong;
            newSong.prev = tail;
            tail = newSong;
        }

        System.out.println(title + " added to playlist!");
    }

    public synchronized void displayPlaylist() {

        if (head == null) {
            System.out.println("Playlist is empty!");
            return;
        }

        Song current = head;
        int count = 1;

        System.out.println("\n----- YOUR PLAYLIST -----");

        while (current != null) {
            System.out.println(count + ". " + current.title);
            current = current.next;
            count++;
        }
    }

    public synchronized Song searchSong(String title) {

        Song current = head;

        while (current != null) {

            if (current.title.equalsIgnoreCase(title)) {
                return current;
            }

            current = current.next;
        }

        return null;
    }

    public synchronized boolean deleteSong(String title) {

        Song current = searchSong(title);

        if (current == null) {
            System.out.println("Song not found!");
            return false;
        }

        if (current == head) {
            head = current.next;
        }

        if (current == tail) {
            tail = current.prev;
        }

        if (current.prev != null) {
            current.prev.next = current.next;
        }

        if (current.next != null) {
            current.next.prev = current.prev;
        }

        System.out.println(current.title + " deleted successfully!");
        return true;
    }

    public synchronized List<Song> getSongs() {
        List<Song> songs = new ArrayList<>();
        Song current = head;

        while (current != null) {
            songs.add(current);
            current = current.next;
        }

        return songs;
    }
}