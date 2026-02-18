package Implementation_LMDirichlet;

import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.*;
import org.apache.lucene.search.similarities.LMDirichletSimilarity;
import org.apache.lucene.store.FSDirectory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.*;

public class Search {

    // Language Model with Dirichlet smoothing (good range for Cranfield: 1500–2500)
    private static final float MU = 2000f;

    private static final String INDEX_DIR    = "files_LMDirichlet";
    private static final String QUERIES_FILE = "cran.qry";
    private static final String RUNFILE      = "lmd_en_simple.txt";
    private static final String RUN_TAG      = "lmd_en_simple";
    private static final int    TOP_K        = 50; // exactly 50 results per query

    public static void main(String[] args) throws Exception {
        try (FSDirectory dir = FSDirectory.open(Paths.get(INDEX_DIR));
             DirectoryReader reader = DirectoryReader.open(dir);
             BufferedWriter out = new BufferedWriter(
                     new OutputStreamWriter(new FileOutputStream(RUNFILE), StandardCharsets.UTF_8))) {

            IndexSearcher searcher = new IndexSearcher(reader);
            searcher.setSimilarity(new LMDirichletSimilarity(MU));

            EnglishAnalyzer analyzer = new EnglishAnalyzer();

            // Simple per-field parsers (no boosts)
            QueryParser titleParser = new QueryParser("title", analyzer);
            QueryParser bodyParser  = new QueryParser("body",  analyzer);
            titleParser.setDefaultOperator(QueryParser.Operator.OR);
            bodyParser.setDefaultOperator(QueryParser.Operator.OR);

            List<String> queries = parseQueries(QUERIES_FILE);
            int qnum = 1;

            for (String qtext : queries) {
                Query qTitle = titleParser.parse(QueryParser.escape(qtext));
                Query qBody  = bodyParser.parse(QueryParser.escape(qtext));

                // Simple Boolean SHOULD over title + body
                BooleanQuery.Builder b = new BooleanQuery.Builder();
                b.add(qTitle, BooleanClause.Occur.SHOULD);
                b.add(qBody,  BooleanClause.Occur.SHOULD);
                Query finalQuery = b.build();

                if (qnum == 1) System.out.println("Q1 => " + finalQuery);

                TopDocs td = searcher.search(finalQuery, TOP_K);
                int rank = 1;
                for (ScoreDoc sd : td.scoreDocs) {
                    Document d = searcher.doc(sd.doc);
                    String docId = d.get("docId");
                    if (docId == null) continue;
                    out.write(String.format(Locale.ROOT,
                            "%d Q0 %s %d %.6f %s%n", qnum, docId, rank, sd.score, RUN_TAG));
                    rank++;
                }
                qnum++;
            }
        }

        System.out.println("LMDirichlet Search Complete! Results saved in " + RUNFILE);
    }

    /** Parse .qry, capturing text under .W for each query id. */
    private static List<String> parseQueries(String filePath) throws Exception {
        List<String> queries = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(filePath), StandardCharsets.UTF_8))) {
            String line, current = null, mode = "";
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.startsWith(".I")) {
                    if (current != null && !current.trim().isEmpty()) queries.add(current.trim());
                    current = "";
                    mode = "";
                } else if (line.startsWith(".W")) {
                    mode = "W";
                } else if (!line.isEmpty() && "W".equals(mode)) {
                    current += line + " ";
                }
            }
            if (current != null && !current.trim().isEmpty()) queries.add(current.trim());
        }
        return queries;
    }
}
