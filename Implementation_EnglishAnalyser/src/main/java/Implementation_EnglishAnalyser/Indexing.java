package Implementation_EnglishAnalyser;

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

/*
Load cran.a..1400 (read .I(ID), .T(Title), .A(Author),.W(body))
Parse document and separate based on fields
Use englishanalyser which will do stopwords removal -> stems words -> tokenizes text into terms 
Lucene document with fields
write all documents inot a directory
print completion message


*/

public class Indexing {

    private static final String INDEX_DIRECTORY = "./files_EnglishAnalyzer";// you will store the index files

    public static void main(String[] args) throws Exception {
        EnglishAnalyzer analyzer = new EnglishAnalyzer();

        try (Directory dir = FSDirectory.open(Paths.get(INDEX_DIRECTORY));//opens the folder to store indexes

        //Created a writer to build the index, CREATE to overvwrite existing
             IndexWriter writer = new IndexWriter(dir,
                     new IndexWriterConfig(analyzer)//config for wrting index 
                             .setOpenMode(IndexWriterConfig.OpenMode.CREATE));//overwrite any existing file
            //open the document and prepared to read it line by line 
             BufferedReader br = new BufferedReader(
                     new InputStreamReader(new FileInputStream("cran.all.1400"), StandardCharsets.UTF_8))) {


            /*
            line = current line

            currentId = document ID

            title, author, body = text buffers

            mode = indicates section we are reading (T, A, or W)
            */
            String line, currentId = null, title = "", author = "", body = "", mode = "";//mode is for tracking which section you are reading
            while ((line = br.readLine()) != null) {
                line = line.trim();//trim whitespaces

                if (line.startsWith(".I")) {
                    //Save previous document 
                    if (currentId != null) addDoc(writer, currentId, title, author, body);
                    currentId = line.split("\\s+")[1];// split.I and index number
                    title = ""; author = ""; body = ""; mode = "";//REset fields
                } else if (line.startsWith(".T")) mode = "T";
                else if (line.startsWith(".A")) mode = "A";
                else if (line.startsWith(".W")) mode = "W";
                else if (!line.isEmpty()) {
                    //if reading a section then append it to the correct place i.e title--> title
                    if ("T".equals(mode))      title  += line + " ";
                    else if ("A".equals(mode)) author += line + " ";
                    else if ("W".equals(mode)) body   += line + " ";
                }
            }
            if (currentId != null) addDoc(writer, currentId, title, author, body);//last doc stored to the index take new document and read
        }

        System.out.println("Indexing complete. Stored in: " + INDEX_DIRECTORY);
    }

    /* Create a doc where:
     *  - docId is a StringField (stored, untokenized)
     *  - title/author/body are TextFields
     *  - content is a TextField (tokenized) = title + author + body
     */
    private static void addDoc(IndexWriter w, String id, String title, String author, String body) throws Exception {
        Document d = new Document();// create a document 
        d.add(new StringField("docId", id, Field.Store.YES)); //(not tokenized)
        d.add(new TextField("title",  nz(title),  Field.Store.YES));//nz to just check if null then make it empty string
        d.add(new TextField("author", nz(author), Field.Store.YES));
        d.add(new TextField("body",   nz(body),   Field.Store.YES));

        String content = (nz(title) + " " + nz(author) + " " + nz(body)).trim();
        d.add(new TextField("content", content, Field.Store.NO));

        w.addDocument(d);//write the doc into index
    }

    private static String nz(String s) { return (s == null) ? "" : s; } //empty fields shouldnt be null
}
