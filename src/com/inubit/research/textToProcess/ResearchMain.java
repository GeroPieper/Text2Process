
package com.inubit.research.textToProcess;

import java.io.File;
import java.io.FileInputStream;
import java.util.Properties;

import com.inubit.research.textToProcess.processing.CoreNlpTreeParser;
import net.frapu.code.visualization.Configuration;

import com.inubit.research.textToProcess.processing.T2PStanfordWrapper;
import com.inubit.research.textToProcess.processing.WordNetWrapper;
import com.inubit.research.textToProcess.processing.FrameNetWrapper;

import com.inubit.research.textToProcess.text.Text;
import com.inubit.research.textToProcess.transform.TextAnalyzer;
import com.inubit.research.textToProcess.worldModel.WorldModel;
import com.inubit.research.textToProcess.worldModel.Action;
import com.inubit.research.textToProcess.worldModel.Flow;

public class ResearchMain {

    public static void main(String[] args) throws Exception {

        if (args.length < 1 || args.length > 2) {
            throw new IllegalArgumentException(
                    "Usage: ResearchMain <input-file> [config-file]"
            );
        }

        Properties experimentConfig = new Properties();

        if (args.length == 2) {
            try (FileInputStream input = new FileInputStream(args[1])) {
                experimentConfig.load(input);
            }
        }

        File inputFile = new File(args[0]);

        if (!inputFile.isFile()) {
            throw new IllegalArgumentException(
                    "Input file not found: " + inputFile
            );
        }

        // Initialize original configuration
        initializeConfiguration();

        // Initialize NLP resources
        WordNetWrapper.init();
        FrameNetWrapper.init();

        String parserVariant = experimentConfig.getProperty("parser", "stanford_2010").trim();
        T2PStanfordWrapper parser;

        switch (parserVariant) {
            case "stanford_2010":
                parser = new T2PStanfordWrapper();
                break;
            case "corenlp":
                parser = new T2PStanfordWrapper(CoreNlpTreeParser::parse);
                break;
            default:
                throw new IllegalArgumentException("Unknown parser variant: " + parserVariant);
        }

        System.out.println("Parser: " + parserVariant);

        Text text = parser.createText(inputFile);

        if (text == null) {
            throw new IllegalStateException("Text parsing failed");
        }

        // Analyze text
        TextAnalyzer analyzer = new TextAnalyzer();

        analyzer.clear();
        analyzer.analyze(text, experimentConfig);

        // Retrieve World Model
        WorldModel world = analyzer.getWorld();

        // Print statistics
        System.out.println("\n--- WORLD MODEL ---");
        System.out.println("Sentences: " + text.getSize());
        System.out.println("Actions: " + world.getActions().size());
        System.out.println("Actors: " + world.getActors().size());
        System.out.println("Resources: " + world.getResources().size());
        System.out.println("Flows: " + world.getFlows().size());

        // Print extracted actions
        System.out.println("\n--- ACTIONS ---");

        for (Action action : world.getActions()) {
            System.out.println(action);
        }

        // Print extracted flows
        System.out.println("\n--- FLOWS ---");

        for (Flow flow : world.getFlows()) {
            System.out.println(flow);
        }
    }

    private static void initializeConfiguration() {

        Configuration config = Configuration.getInstance();

        setDefault(config, Constants.CONF_GENERATE_ADD_UNKNOWN_PT, "1");
        setDefault(config, Constants.CONF_GENERATE_BB_POOLS, "1");
        setDefault(config, Constants.CONF_GENERATE_DATA_OBJECTS, "0");
        setDefault(config, Constants.CONF_GENERATE_HIGHLIGHT_META_ACTIONS, "0");
        setDefault(config, Constants.CONF_GENERATE_REMOVE_LOW_ENT_NODES, "1");
        setDefault(config, Constants.CONF_LANESO_ALWAYS_CREATE_MSG_EVT, "0");
    }

    private static void setDefault(
            Configuration config,
            String key,
            String value) {

        String currentValue = config.getProperty(key);

        if (currentValue == null || currentValue.isEmpty()) {
            config.setProperty(key, value);
        }
    }
}
