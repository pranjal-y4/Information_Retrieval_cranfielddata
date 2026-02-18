package Implementation_LMDirichlet;

import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;

public class Indexing {

    private static final String INDEX_DIRECTORY = "./files_LMDirichlet"; //

    public static void main(String[] args) throws Exception {
        EnglishAnalyzer analyzer = new EnglishAnalyzer();

        try (Directory dir = FSDirectory.open(Paths.get(INDEX_DIRECTORY));
             IndexWriter writer = new IndexWriter(
                     dir, new IndexWriterConfig(analyzer).setOpenMode(IndexWriterConfig.OpenMode.CREATE));
             BufferedReader br = new BufferedReader(
                     new InputStreamReader(new FileInputStream("cran.all.1400"), StandardCharsets.UTF_8))) {

            String line, currentId = null, title = "", author = "", body = "", mode = "";
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.startsWith(".I")) {
                    if (currentId != null) addDoc(writer, currentId, title, author, body);
                    currentId = line.split("\\s+")[1];
                    title = ""; author = ""; body = ""; mode = "";
                } else if (line.startsWith(".T")) mode = "T";
                else if (line.startsWith(".A")) mode = "A";
                else if (line.startsWith(".W")) mode = "W";
                else if (!line.isEmpty()) {
                    if ("T".equals(mode))      title  += line + " ";
                    else if ("A".equals(mode)) author += line + " ";
                    else if ("W".equals(mode)) body   += line + " ";
                }
            }
            if (currentId != null) addDoc(writer, currentId, title, author, body);
        }

        System.out.println("LMDirichlet Indexing Complete! Stored in " + INDEX_DIRECTORY);
    }

    private static void addDoc(IndexWriter w, String id, String title, String author, String body) throws Exception {
        Document d = new Document();
        d.add(new StringField("docId", id, Field.Store.YES));     // stored ID (untokenized)
        d.add(new TextField("title",  nz(title),  Field.Store.YES)); // EnglishAnalyzer
        d.add(new TextField("author", nz(author), Field.Store.YES));
        d.add(new TextField("body",   nz(body),   Field.Store.YES));

        // Optional single-field content (not used in this run, but handy for future tests)
        d.add(new TextField("content",
                (nz(title) + " " + nz(author) + " " + nz(body)).trim(),
                Field.Store.NO));

        w.addDocument(d);
    }

    private static String nz(String s) { return (s == null) ? "" : s; }
}
