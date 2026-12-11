public class Song {

    String title;
    String filePath;

    Song prev;
    Song next;

    public Song(String title, String filePath) {
        this.title = title;
        this.filePath = filePath;
        this.prev = null;
        this.next = null;
    }
}