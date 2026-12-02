package com.inubit.research.textToProcess.processing;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.inubit.research.textToProcess.text.T2PSentence;
import edu.stanford.nlp.ling.Word;
import edu.stanford.nlp.trees.Tree;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

public final class CoreNlpTreeParser {
    private static final String SERVER = "http://127.0.0.1:9000";
    private static final String OPTIONS =
            "{\"annotators\":\"tokenize,ssplit,pos,parse\","
            + "\"tokenize.whitespace\":\"true\","
            + "\"ssplit.isOneSentence\":\"true\","
            + "\"parse.buildgraphs\":\"false\","
            + "\"outputFormat\":\"json\"}";

    public static Tree parse(T2PSentence sentence) {
        List<String> tokens = sentence.stream().map(Word::word).collect(Collectors.toList());
        HttpURLConnection connection = null;

        try {
            URL url = new URL(SERVER + "?properties=" + URLEncoder.encode(OPTIONS, "UTF-8"));
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(60_000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "text/plain; charset=UTF-8");

            try (OutputStream body = connection.getOutputStream()){
                body.write(String.join(" ", tokens).getBytes(StandardCharsets.UTF_8));
            }

            try (InputStreamReader reply = new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8)) {
                JsonArray sentences = JsonParser.parseReader(reply).getAsJsonObject().getAsJsonArray("sentences");
                if (sentences.size() != 1) {
                    throw new IllegalStateException("Expected exactly one sentence");
                }

                String parse = sentences.get(0).getAsJsonObject().get("parse").getAsString();
                Tree tree = Tree.valueOf(parse);
                if (tree == null || !tokens.equals(tree.getLeaves().stream().map(Tree::value).collect(Collectors.toList()))) {
                    throw new IllegalStateException("CoreNLP tree leaves differ form the tokens of sentence " + sentence.getID());
                }
                return tree;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not read the CoreNLP tree from " + SERVER, e);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

}
