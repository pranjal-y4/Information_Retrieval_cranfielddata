package Implementation_EnglishAnalyser;

import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.*;
import org.apache.lucene.search.similarities.BM25Similarity;
import org.apache.lucene.store.FSDirectory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.*;



public class Search {

    // Use BM25
    private static final BM25Similarity BM25 = new BM25Similarity(); // default k1=1.2, b=0.75

    private static final String INDEX_DIR    = "files_EnglishAnalyzer"; // Relative path to existing Lucene index dir
    private static final String QUERIES_FILE = "cran.qry"; // INput file with CRAN queries 
    private static final String RUNFILE      = "bm25_en_simple.txt"; // OUtput file name on which we run trec_eval
    private static final String RUN_TAG      = "bm25_en_simple"; //System tag that appears on each output line
    private static final int    TOP_K        = 50; // returns exactly 50 results per query

    public static void main(String[] args) throws Exception { //program entrypoint
    //opens on disk index directory
        try (FSDirectory dir = FSDirectory.open(Paths.get(INDEX_DIR));
             DirectoryReader reader = DirectoryReader.open(dir); //open reader
             BufferedWriter out = new BufferedWriter( // create buffer text writer
                     new OutputStreamWriter(new FileOutputStream(RUNFILE), StandardCharsets.UTF_8))) {

            IndexSearcher searcher = new IndexSearcher(reader); //object that executed queries over the index
            searcher.setSimilarity(BM25); //we will use bm25 for scoring instead of default

            // Use englishanalyser for parsing process 
            EnglishAnalyzer analyzer = new EnglishAnalyzer();

            // Parser will parse text against title and body
            QueryParser titleParser = new QueryParser("title", analyzer);
            QueryParser bodyParser  = new QueryParser("body",  analyzer);

            //This is just to ensure that it matches if either field is present due to which we have OR
            titleParser.setDefaultOperator(QueryParser.Operator.OR);
            bodyParser.setDefaultOperator(QueryParser.Operator.OR);

            List<String> queries = parseQueries(QUERIES_FILE); //read all query texts from cran.qry (that too only .W section)
            //Query id counter starting at 1 
            int qnum = 1;

            //Loop over each query text
            for (String qtext : queries) {

                // Parse escaped query text for 'title' (escape handles + - && || ! ( ) { } [ ] ^ " ~ * ? : \ /).
                Query qTitle = titleParser.parse(QueryParser.escape(qtext));
                Query qBody  = bodyParser.parse(QueryParser.escape(qtext));

                // Simple Boolean SHOULD combo of title and body
                BooleanQuery.Builder b = new BooleanQuery.Builder(); // Builder for a composite Boolean query.
                
                b.add(qTitle, BooleanClause.Occur.SHOULD); // Added title clause as SHOULD (optional but boosts score if matched).
                b.add(qBody,  BooleanClause.Occur.SHOULD);
                Query finalQuery = b.build();

                if (qnum == 1) System.out.println("Q1 => " + finalQuery);

                TopDocs top = searcher.search(finalQuery, TOP_K); // Execute search and keep only top-K hits (by BM25 score).
                int rank = 1;
                for (ScoreDoc sd : top.scoreDocs) { //iterate over each scored hit
                    Document d = searcher.doc(sd.doc);
                    String docId = d.get("docId");// read extrenal docid 
                    if (docId == null) continue;
                    // Write one line in TREC run format using a locale-stable formatter.
                    out.write(String.format(Locale.ROOT,
                            "%d Q0 %s %d %.6f %s%n", qnum, docId, rank, sd.score, RUN_TAG));
                    rank++;
                }
                qnum++;
            }
        }

        System.out.println("Search complete. 50 results/query written to " + RUNFILE);
    }

    /** Parse .qry, capturing text under .W for each query id. */
    private static List<String> parseQueries(String filePath) throws Exception {
        //Store all extracted queries
        List<String> queries = new ArrayList<>();
        //open the file and read it line by line
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(filePath), StandardCharsets.UTF_8))) {
            
            // line is the curent line being read
            //current - the text of the query collecting
            //mode is to check if you are in .W 
            String line, current = null, mode = "";
            while ((line = br.readLine()) != null) {
                line = line.trim(); // detect markers .I and .W
                
                // If i find .I then the previous query stored in current is finished, add it queries list and start new query
                if (line.startsWith(".I")) {
                    if (current != null && !current.trim().isEmpty()) queries.add(current.trim());
                    current = "";
                    mode = "";
                
                //every text is query until you hit another .I
                } else if (line.startsWith(".W")) {
                    mode = "W";

                //If im inside a .W block, append each line to the current query.
                } else if (!line.isEmpty() && "W".equals(mode)) {
                    current += line + " ";
                }
            }
            //loop ends and last query added to current
            if (current != null && !current.trim().isEmpty()) queries.add(current.trim());
        }
        return queries;
    }
}
