package Implementation_Custom;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.CharArraySet;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Analyzer.TokenStreamComponents;

import org.apache.lucene.analysis.core.LowerCaseFilter;
import org.apache.lucene.analysis.core.StopFilter;
import org.apache.lucene.analysis.core.FlattenGraphFilter;

import org.apache.lucene.analysis.miscellaneous.ASCIIFoldingFilter;
import org.apache.lucene.analysis.miscellaneous.LengthFilter;

import org.apache.lucene.analysis.standard.ClassicFilter;
import org.apache.lucene.analysis.standard.ClassicTokenizer;

import org.apache.lucene.analysis.synonym.SynonymGraphFilter;
import org.apache.lucene.analysis.synonym.SynonymMap;

import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.analysis.en.KStemFilter;
import org.apache.lucene.analysis.en.PorterStemFilter;

import org.apache.lucene.analysis.shingle.ShingleFilter;

import org.apache.lucene.util.CharsRef;

import java.io.BufferedReader;
import java.io.FileReader;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

/*

Why this and what wil I keep here :
1. Classic Tokenizer to split texts into token 
2. ClassifFilter normaize punctuation and stuff
3. ASCII folding filter - converts accented chaacters
4. Lnegth Filter
5. Lower case
6. stop filter removes common+custom stopwords
8. stemming title->kstem(gentle), other fields-> kstem+porter (stronger)
9. bigram  - build 2 word phrases for phrase matching 

*/
public class CranAnalyzer extends Analyzer {

    // This ive added to ensure char less than 2 and more than 40 tokens to be removed -> long tokens can hurt relevance
    private static final int MIN_LEN = 2;
    private static final int MAX_LEN = 40;

    // we have not used it 
    private final Path currentRelativePath = Paths.get("").toAbsolutePath();

    //This is main analyser pipeline 
    @Override
    protected TokenStreamComponents createComponents(String fieldName) { //Lucene calls this per field to build the tokenizer+filter chain. fieldName lets you customize by field.
        //handles punctuation, acronyms, numbers in a traditional way while tokenizing 
        ClassicTokenizer tokenizer = new ClassicTokenizer();

        TokenStream stream = new ClassicFilter(tokenizer); //normalizes certain tokenization
        stream = new ASCIIFoldingFilter(stream); //converts accented characters to ASCII (é → e), so “aéronautique” matches “aeronautique”.
        stream = new LengthFilter(stream, MIN_LEN, MAX_LEN); //length filter
        stream = new LowerCaseFilter(stream); //lowercases everything for case-insensitive matching.

        // Build stop set: English + your extra list
        CharArraySet stop = new CharArraySet(EnglishAnalyzer.ENGLISH_STOP_WORDS_SET, true);
        stop.addAll(Arrays.asList(Constants.EXTRA_STOP));
        stream = new StopFilter(stream, stop);

        // Stemming: titles -> KStem only; others -> KStem + Porter WHY? BECAUSE TTITLES SHOULDNT BE TREATED AGRRESIVELY AND THEY ARE ALREDAY SHORT
        TokenStream stemmed = new KStemFilter(stream);
        if (!Constants.FIELD_TITLE.equals(fieldName) && !Constants.FIELD_TITLE_BI.equals(fieldName)) {
            stemmed = new PorterStemFilter(stemmed);
        }

        // Bigram fields: creating bigrams for bigram fields shown
        if (Constants.FIELD_TITLE_BI.equals(fieldName) || Constants.FIELD_BODY_BI.equals(fieldName)) {
            ShingleFilter sh = new ShingleFilter(stemmed, 2, 2);
            sh.setOutputUnigrams(false); //remove sngle wrods
            return new TokenStreamComponents(tokenizer, sh);
            //e.g., “boundary layer separation” turns into “boundary_layer”, “layer_separation”. are built from normalized tokens.
        }

        return new TokenStreamComponents(tokenizer, stemmed);
    }

    
}
