package Implementation_Custom;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.FieldType;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.store.FSDirectory;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.nio.file.Paths;



/** Parses cran.all.1400 and indexes with term vectors for PRF. */
public class Indexing {

    public static void main(String[] args) throws Exception {
        Analyzer analyzer = new CranAnalyzer();
        IndexWriterConfig iwc = new IndexWriterConfig(analyzer); // tells lucene how to write index using our analyser
        iwc.setOpenMode(IndexWriterConfig.OpenMode.CREATE); //new index and overwrite old one

        IndexWriter writer = null;
        BufferedReader br = null;
        try {
            writer = new IndexWriter(FSDirectory.open(Paths.get(Constants.INDEX_DIR)), iwc); // open folder to store these lucene index
            br = new BufferedReader(new FileReader(Constants.CRAN_DOCS));//read dataset line 

            String line, id = null, title = "", author = "", body = "";
            String mode = "";

            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.startsWith(".I")) {
                    if (id != null) addDoc(writer, id, title, author, body);
                    id = line.split("\\s+")[1];
                    title = author = body = "";
                    mode = "";
                } else if (line.startsWith(".T")) {
                    mode = "T";
                } else if (line.startsWith(".A")) {
                    mode = "A";
                } else if (line.startsWith(".W")) {
                    mode = "W";
                } else if (!line.isEmpty()) {
                    if ("T".equals(mode)) title += line + " ";
                    else if ("A".equals(mode)) author += line + " ";
                    else if ("W".equals(mode)) body += line + " ";
                }
            }
            if (id != null) addDoc(writer, id, title, author, body);

            System.out.println("Indexing complete. Stored in: " + Constants.INDEX_DIR);
        } finally {
            if (br != null) try { br.close(); } catch (Exception ignore) {}
            if (writer != null) try { writer.close(); } catch (Exception ignore) {}
        }
    }

    private static void addDoc(IndexWriter w, String id, String title, String author, String body) throws IOException {
        Document d = new Document();
        // stringfield stores document ID as is
        d.add(new StringField(Constants.FIELD_DOCID, id, Field.Store.YES));

        // TV (Term vectors)- Per document and per field, Lucene can store a mini inverted list of the tokens found in that doc/field
        // PRF needs to read top-doc term frequencies quickly for the BODY field. Term vectors make this fast and lightweight
        FieldType tvType = new FieldType(TextField.TYPE_STORED);
        tvType.setStoreTermVectors(true); //store the term list + per-doc frequencies > original text is also stored
        tvType.setStoreTermVectorPositions(true); //also store positions for each term
        tvType.setStoreTermVectorOffsets(true); //also store character offsets

        //This will be used for PRF, do not want to store original text
        FieldType tvTypeNOStore = new FieldType(TextField.TYPE_NOT_STORED);
        tvTypeNOStore.setStoreTermVectors(true);
        tvTypeNOStore.setStoreTermVectorPositions(true);
        tvTypeNOStore.setStoreTermVectorOffsets(true);

        String all = (nz(title) + " " + nz(author) + " " + nz(body)).trim();

        // Adding fields to the docvument we need the stored document tytypestore for PRF
        d.add(new Field(Constants.FIELD_TITLE,  nz(title),  tvType));
        d.add(new Field(Constants.FIELD_AUTHOR, nz(author), tvType));
        d.add(new Field(Constants.FIELD_BODY,   nz(body),   tvType));

        // Bigram fields (only tokens are good enough)>skip oiginal storinf of term vectors
        d.add(new Field(Constants.FIELD_ALL,    all,        tvTypeNOStore));
        d.add(new Field(Constants.FIELD_TITLE_BI, nz(title), tvTypeNOStore));
        d.add(new Field(Constants.FIELD_BODY_BI,  nz(body),  tvTypeNOStore));

        w.addDocument(d);
    }

    private static String nz(String s) { return (s == null) ? "" : s; }
}
