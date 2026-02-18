package Implementation_Custom;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.Term;
import org.apache.lucene.index.Terms;
import org.apache.lucene.index.TermsEnum;
import org.apache.lucene.index.PostingsEnum;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.*;
import org.apache.lucene.search.similarities.BM25Similarity;
import org.apache.lucene.store.FSDirectory;
import org.apache.lucene.util.BytesRef;
import org.apache.lucene.util.QueryBuilder;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Paths;
import java.util.*;

public class Search {

    public static void main(String[] args) throws Exception {
        Analyzer analyzer = new CranAnalyzer();

        DirectoryReader reader = DirectoryReader.open(FSDirectory.open(Paths.get(Constants.INDEX_DIR))); //opne dir
        IndexSearcher searcher = new IndexSearcher(reader); // create searcher over that reader
        searcher.setSimilarity(new BM25Similarity(Constants.BM25_K1, Constants.BM25_B)); // Set bm25 with your tuned parameters

        // fields + boosts (includes bigrams)
        String[] fields = {
                Constants.FIELD_TITLE, Constants.FIELD_BODY, Constants.FIELD_AUTHOR, Constants.FIELD_ALL,
                Constants.FIELD_TITLE_BI, Constants.FIELD_BODY_BI
        };
        Map<String, Float> boosts = new HashMap<String, Float>(); //per field boost map 
        boosts.put(Constants.FIELD_TITLE,     Constants.BOOST_TITLE);
        boosts.put(Constants.FIELD_BODY,      Constants.BOOST_BODY);
        boosts.put(Constants.FIELD_AUTHOR,    Constants.BOOST_AUTHOR);
        boosts.put(Constants.FIELD_ALL,       Constants.BOOST_ALL);
        boosts.put(Constants.FIELD_TITLE_BI,  Constants.BOOST_BIGRAMS);
        boosts.put(Constants.FIELD_BODY_BI,   Constants.BOOST_BIGRAMS);

        MultiFieldQueryParser parser = new MultiFieldQueryParser(fields, analyzer, boosts); //MFQP
        parser.setDefaultOperator(QueryParser.Operator.OR); // Default: OR between terms any term match will contribute to the score.

        // Reusable bigram-only parsers (they depend on the analyzer which handles fieldName inside createComponents)
        QueryParser biTitleParser = new QueryParser(Constants.FIELD_TITLE_BI, analyzer); // Single-field parser for title_bi and body_bi
        QueryParser biBodyParser  = new QueryParser(Constants.FIELD_BODY_BI, analyzer);

        List<String> queries = loadCranQueries(Constants.CRAN_QUERIES); // Read .W text(body) from cran.qry. > check crananalyser and how parsing is done when .W is present

        BufferedWriter out = new BufferedWriter(new FileWriter(Constants.RUNFILE));  // Open runfile writer.
        try {
            int qnum = 1; // Query id counter.
            QueryBuilder qb = new QueryBuilder(analyzer);  // Helper to build phrase queries.

            for (String raw : queries) { // For each raw Cranfield query text...
                String qtext = cleanQuery(raw); // Lowercase + remove filler words.
                if (qtext.isEmpty()) {
                    // pad NA results if query becomes empty
                    for (int i = 0; i < Constants.MAX_HITS; i++) { // Output 50 NA rows.
                        out.write(String.format(Locale.ROOT, "%d Q0 %s %d %.6f custom\n",
                                qnum, "NA", (i + 1), 0.0));
                    }
                    qnum++;
                    continue;
                }

                // Escape specail chars
                String esc = QueryParser.escape(qtext); // Escape Lucene special chars.

                // Base multi-field query with bossts
                Query base = parser.parse(esc); // Parse against all fields with boosts.

                // Phrase boosts
                Query pTitle = qb.createPhraseQuery(Constants.FIELD_TITLE, qtext, Constants.TITLE_PHRASE_SLOP); // Build a phrase query in title
                Query pBody  = qb.createPhraseQuery(Constants.FIELD_BODY,  qtext, Constants.BODY_PHRASE_SLOP); // Build a phrase query in body

                List<Query> shoulds = new ArrayList<Query>(); // Collect clauses to combine. later given to boolean query
                shoulds.add(base); // Always include base multi-field query.
                if (pTitle != null) shoulds.add(new BoostQuery(pTitle, Constants.BOOST_TITLE_PHRASE));  // If a phrase could be made for title+add boost 
                if (pBody  != null) shoulds.add(new BoostQuery(pBody,  Constants.BOOST_BODY_PHRASE)); 

                // Bigram fields (parser will use analyzer with fieldName -> outputs shingles)
                Query biTitle = biTitleParser.parse(esc); // Parse text into title_bi (2-grams only).
                Query biBody  = biBodyParser.parse(esc); // Parse text into body_bi (2-grams only).
                shoulds.add(new BoostQuery(biTitle, Constants.BOOST_BIGRAMS)); // Boost bigrams.
                shoulds.add(new BoostQuery(biBody,  Constants.BOOST_BIGRAMS));

                // Combine + MSM
                BooleanQuery.Builder b = new BooleanQuery.Builder(); // Combine all with SHOULD.
                for (Query q : shoulds) b.add(q, BooleanClause.Occur.SHOULD); 
                b.setMinimumNumberShouldMatch(parseMinShouldMatch(Constants.MIN_SHOULD_MATCH, shoulds.size())); // Enforce MSM (e.g., "1").
                Query finalQ = b.build(); // Final first-pass query.

                // Gentle PRF (RM3-like)
                /*
                Idea of PRF : top documents and then top terms within these docs
                RM3 is specific algo where you combine both mentioned above using alpha
                */
                if (Constants.USE_PRF) {
                    TopDocs seed = searcher.search(finalQ, Math.max(Constants.PRF_DOCS, 50)); // Get at least PRF_DOCS (min 50) hits.
                    Query prf = buildRm3Query(searcher, seed, qtext, Constants.PRF_DOCS, Constants.PRF_TERMS, Constants.PRF_ALPHA); // extract imp terms
                    // Build feedback OR-query from BODY term vectors.
                    if (prf != null) { // If expansion exists,
                        BooleanQuery.Builder mix = new BooleanQuery.Builder();
                        mix.add(new BoostQuery(finalQ, Constants.PRF_ALPHA), BooleanClause.Occur.SHOULD); // Mix original with weight alpha.
                        mix.add(new BoostQuery(prf,   1.0f - Constants.PRF_ALPHA), BooleanClause.Occur.SHOULD); // Mix PRF query with (1 - alpha).
                        finalQ = mix.build(); // mix original + PRF query for better knwoldge.
                    }
                }

                // First pass + proximity rerank
                TopDocs firstPass = searcher.search(finalQ, Math.max(Constants.RERANK_WINDOW, 200));// run query and get top results
                Query prox = buildProximityQuery(qb, qtext);//strong proximity for re ranking top docs
                TopDocs reranked = (prox != null) //rescroing topdocs using proximity
                        ? QueryRescorer.rescore(searcher, firstPass, prox, Constants.RERANK_LAMBDA, Constants.RERANK_WINDOW)
                        : firstPass;

                // Write EXACTLY MAX_HITS rows per query
                ScoreDoc[] hits = reranked.scoreDocs;
                int n = Math.min(Constants.MAX_HITS, hits.length);
                for (int i = 0; i < n; i++) {
                    Document d = searcher.doc(hits[i].doc);
                    out.write(String.format(Locale.ROOT, "%d Q0 %s %d %.6f custom\n",
                            qnum, d.get(Constants.FIELD_DOCID), (i + 1), hits[i].score));
                }
                // pad if  - empty
                for (int i = n; i < Constants.MAX_HITS; i++) {
                    out.write(String.format(Locale.ROOT, "%d Q0 %s %d %.6f custom\n",
                            qnum, "NA", (i + 1), 0.0));
                }

                qnum++;
            }
        } finally {
            try { out.close(); } catch (IOException ignore) {}
            try { reader.close(); } catch (IOException ignore) {}
        }

        System.out.println("Search complete. Results saved in " + Constants.RUNFILE);
    }


    // Cranfield queries: only text under .W because only .I and .W is present 
    // Query - .I and .W but document has - .I, .T, .A, .W
    private static List<String> loadCranQueries(String path) throws IOException {
        List<String> qs = new ArrayList<String>();
        BufferedReader br = new BufferedReader(new FileReader(path));
        try {
            String line, cur = null, mode = "";
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.startsWith(".I")) {
                    if (cur != null && !cur.trim().isEmpty()) qs.add(cur.trim());
                    cur = "";
                    mode = "";
                } else if (line.startsWith(".W")) {
                    mode = "W";
                } else if (!line.isEmpty() && "W".equals(mode)) {
                    cur += line + " ";
                }
            }
            if (cur != null && !cur.trim().isEmpty()) qs.add(cur.trim());
        } finally {
            try { br.close(); } catch (IOException ignore) {}
        }
        return qs;
    }

    // Strip Cranfield “filler” tokens before parsing
    private static String cleanQuery(String q) {
        String lower = q.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        String[] toks = lower.split("\\s+");
        for (int i = 0; i < toks.length; i++) {
            String tok = toks[i];
            if (tok.length() < 2) continue;
            if (Constants.EXTRA_STOP.contains(tok)) continue;
            sb.append(tok).append(' ');
        }
        return sb.toString().trim();
    }

//MSM basically ensrues how many clause or words should match ? clause is going to be should match
//mm how many should match
//clauses all the bigrams or field queries in total
    private static int parseMinShouldMatch(String mm, int clauses) {
        try {
            if (mm == null || mm.trim().isEmpty()) return Math.max(1, clauses / 2); //min 1 and clause = cluse/2
            mm = mm.trim();
            if (mm.contains("<") && mm.endsWith("%")) { // imagine you get "2<75%"
                String[] parts = mm.split("<"); //["2","75%"] basically split from <
                int base = Integer.parseInt(parts[0]);  // base = 2
                String pctStr = parts[1].substring(0, parts[1].length() - 1);
                int pct = Integer.parseInt(pctStr); //extract pct=75
                int byPct = Math.round(clauses * (pct / 100f)); //"apply pct on cluase" so 75% of clause
                return Math.min(clauses, Math.max(base, byPct));// max[2,4]> 4
            } else if (mm.endsWith("%")) { //75%
                int pct = Integer.parseInt(mm.substring(0, mm.length() - 1)); //pct=75
                return Math.max(1, Math.round(clauses * (pct / 100f))); //same calc
            } else { //3 convert string into number thats it 
                return Math.max(1, Math.min(clauses, Integer.parseInt(mm)));
            }
        } catch (Exception e) { //deafult to half the terms should match
            return Math.max(1, clauses / 2);
        }
    }

    /** Stronger phrase/proximity query for reranking. */
    private static Query buildProximityQuery(QueryBuilder qb, String qtext) {
        BooleanQuery.Builder b = new BooleanQuery.Builder();// combine mutliple queries with should or or
        Query pt = qb.createPhraseQuery(Constants.FIELD_TITLE, qtext, Constants.TITLE_PHRASE_SLOP); //create phrase query based on slop value
        Query pb = qb.createPhraseQuery(Constants.FIELD_BODY,  qtext, Constants.BODY_PHRASE_SLOP);
        if (pt != null) b.add(new BoostQuery(pt, 2.0f), BooleanClause.Occur.SHOULD); //if tit;e contains then strong bosst
        if (pb != null) b.add(new BoostQuery(pb, 1.3f), BooleanClause.Occur.SHOULD);//both are optional and this is dont to re rank 
        Query q = b.build();//build final query
        if (q instanceof BooleanQuery) {
            BooleanQuery bq = (BooleanQuery) q;
            if (bq.clauses().isEmpty()) return null;//if no phrase queries then return null
        }
        return q;
    }

//This is for RM3 in PRF ->
/*
Look at top doc > find important words > add them to query
*/
    private static Query buildRm3Query(IndexSearcher searcher, TopDocs seed,
                                       String originalText, int fbDocs, int fbTerms, float alpha) throws IOException {
        IndexReader reader = searcher.getIndexReader();
        final int totalDocs = reader.numDocs();
        //fbdocs = prf_docs, seed = min 50 docs 
        //storage for terms scores
        Map<String, Double> termScores = new HashMap<>();
        //how many feednack doc to use ?
        int use = Math.min(fbDocs, seed.scoreDocs.length);

//loop over top doc
        for (int i = 0; i < use; i++) {
            ScoreDoc sd = seed.scoreDocs[i];
            int docId = sd.doc;
            // weight high ranked doc more
            double docWeight = 1.0 / Math.log(2 + i);

            //list of all terms+their frequency in the doc 
            Terms tv = reader.getTermVector(docId, Constants.FIELD_BODY);
            if (tv == null) continue;

            // read each term
            TermsEnum te = tv.iterator();
            BytesRef term;
            while ((term = te.next()) != null) {
                String termText = term.utf8ToString();
                // clean the terms > skip short terms, stopwrods or custom words
                if (termText.length() < 2 || EnglishAnalyzer.ENGLISH_STOP_WORDS_SET.contains(termText)
                        || Constants.EXTRA_STOP.contains(termText)) continue;

                // get term freq
                PostingsEnum pe = te.postings(null, PostingsEnum.FREQS);
                int tf = 0;
                if (pe != null) {
                    if (pe.nextDoc() != PostingsEnum.NO_MORE_DOCS) {
                        tf = pe.freq();
                    }
                }
                if (tf <= 0) continue;

                //COmpute IDF
                long df = reader.docFreq(new Term(Constants.FIELD_BODY, termText));
                double idf = (df > 0) ? Math.log((totalDocs + 1.0) / (df + 1.0)) : 1.0;

                //computer contribution score basically build ranking like "boundary"->5.1
                double contrib = docWeight * (tf * idf);
                termScores.merge(termText, contrib, Double::sum);
            }
        }

        if (termScores.isEmpty()) return null;

        // pick top-N terms by score
        List<Map.Entry<String, Double>> entries = new ArrayList<>(termScores.entrySet());
        //sort the terms
        entries.sort((a,b) -> Double.compare(b.getValue(), a.getValue())); // descending

        BooleanQuery.Builder b = new BooleanQuery.Builder();
        int added = 0;
        for (Map.Entry<String, Double> e : entries) {// pick top terms
            if (added >= fbTerms) break;
            b.add(new TermQuery(new Term(Constants.FIELD_BODY, e.getKey())), BooleanClause.Occur.SHOULD);
            added++;
        }
        Query q = b.build();
        if (!(q instanceof BooleanQuery) || ((BooleanQuery) q).clauses().isEmpty()) return null;
        return q;
    }
}
