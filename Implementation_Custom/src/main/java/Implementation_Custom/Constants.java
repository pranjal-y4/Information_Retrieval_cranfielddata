package Implementation_Custom;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/*

Main work of this constants.java will be i will specify 
1. File paths 
2. BM25 parametes k1 and b 
3. Ranking limits( top 50, rerank 200)
4. boosts 
5. PRF and fusion param
6. stopwords extra

*/



public final class Constants {

    private Constants() {}

    // Paths
    public static final String INDEX_DIR    = "files_Custom";
    public static final String CRAN_DOCS    = "cran.all.1400";
    public static final String CRAN_QUERIES = "cran.qry";

    // Runfile
    public static final String RUNFILE      = "custom_bm25_p5.txt";
    public static final String RUN_ID       = "custom";

    // BM25 parameters
    public static final float BM25_K1 = 1.0f;
    public static final float BM25_B  = 0.40f;

    // Retrieval & ranking
    public static final int MAX_HITS      = 50; //i always output 50 rows per query
    public static final int RERANK_WINDOW = 200; 
    // after bm25 we dont rerank 1400 documents but only top 200 to get recsored with proximity evidence. after this then we take top 50(higher preciison)
    public static final float RERANK_LAMBDA = 0.6f; //how much proximity score will influnce the final ranking so its 0.6f which is 60% proximity based and 40% BM25 score

    // Field names
    public static final String FIELD_DOCID    = "docId";
    public static final String FIELD_TITLE    = "title";
    public static final String FIELD_AUTHOR   = "author";
    public static final String FIELD_BODY     = "body";
    public static final String FIELD_ALL      = "all";
    public static final String FIELD_TITLE_BI = "title_bi"; //(bigram fields)
    public static final String FIELD_BODY_BI  = "body_bi";

    // Field boosts
    public static final float BOOST_TITLE        = 3.2f; //titles are most relevant
    public static final float BOOST_BODY         = 1.0f;
    public static final float BOOST_AUTHOR       = 0.4f;
    public static final float BOOST_ALL          = 0.25f;
    public static final float BOOST_TITLE_PHRASE = 2.6f;
    public static final float BOOST_BODY_PHRASE  = 1.3f;
    public static final float BOOST_BIGRAMS      = 1.1f;

    // Phrases --how tight phrases much match so title strictire and body is bit looser
    // slop=0 exact phrase match, slop=1, 1 extra word between them, 2 then upto 2 words between them 
    public static final int TITLE_PHRASE_SLOP = 1;
    public static final int BODY_PHRASE_SLOP  = 2;

    // Query logic - When you combine many SHOULD clauses require at least 1 to match.
    public static final String MIN_SHOULD_MATCH = "1";

    // PRF (pseudo-relevance feedback) 
    public static final boolean USE_PRF  = true;
    public static final int     PRF_DOCS = 8; // system takes 8 top bm25 documents - extracts term vectors from the body of each -- uses their most frequent terms to expand the query
    public static final int     PRF_TERMS= 10; //calculate term scored = tf*idf*docweight--> pick the 10 highest scoring terms and create OR query
    public static final float   PRF_ALPHA= 0.60f; //mising between original and expanded which is 60% original and 40% PRF

    // RRF Fusion - This controls fusion of multiple ranking signals (BM25 + bigrams + phrases).
    public static final boolean USE_RRF   = true;
    public static final int     RRF_K     = 60; //smoothing constant
    public static final int     RRF_DEPTH = 200; //how many documents from each ranking to be considred 

    // Backfill- final runfile must contain exactly 50 rows per query
    public static final int MIN_ROWS_PER_QID = 50;

    // Extra stopwords
    public static final Set<String> EXTRA_STOP;
    public static final Set<String> STOP_WORDS;

    static {
        Set<String> s = new HashSet<>();
        Collections.addAll(s,
                "problem", "method", "methods", "study", "studies",
                "investigate", "investigation", "analysis", "analyses",
                "what", "which", "how", "when", "where", "why",
                "approach", "paper", "result", "results", "using",
                "propose", "proposed", "based", "application", "applications",
                "performance", "data", "information", "technique", "techniques"
        );
        EXTRA_STOP = Collections.unmodifiableSet(s);
        STOP_WORDS = Collections.unmodifiableSet(new HashSet<>(EXTRA_STOP));
    }
}
