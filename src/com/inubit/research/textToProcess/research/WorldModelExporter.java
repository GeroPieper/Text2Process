
package com.inubit.research.textToProcess.research;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import com.inubit.research.textToProcess.text.Text;
import com.inubit.research.textToProcess.text.T2PSentence;
import com.inubit.research.textToProcess.transform.AnalyzedSentence;
import com.inubit.research.textToProcess.transform.ConjunctionElement;
import com.inubit.research.textToProcess.worldModel.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class WorldModelExporter {

    private final Gson gson = new GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls()
            .create();

    private final Map<SpecifiedElement, String> ids =
            new IdentityHashMap<>();

    private final Path outputDirectory;

    private int stageCounter = 0;

    public WorldModelExporter(Path outputDirectory) {
        try {
            Files.createDirectories(outputDirectory);

            this.outputDirectory = Files.createTempDirectory(
                    outputDirectory, "run-");

            System.out.println("[EXPORT DIRECTORY] "
                    + this.outputDirectory);

        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String getId(SpecifiedElement element) {
        return ids.computeIfAbsent(
                element, e -> "e" + (ids.size() + 1));
    }

    public void writeSnapshot(
            String stage,
            String variant,
            Text text,
            WorldModel world,
            List<AnalyzedSentence> analyzedSentences
    ) {
        Snapshot snapshot = new Snapshot();

        List<Object> sentences = new ArrayList<>();
        List<Object> sentenceAnalysis = new ArrayList<>();
        List<Object> flows = new ArrayList<>();

        for (T2PSentence sentence : text.getSentences()) {
            sentences.add(row(
                    "id", sentence.getID(),
                    "text", sentence.toStringFormated()
            ));
        }

        Map<String, Object> worldMembership = row(
                "action_ids", snapshot.references(world.getActions()),
                "actor_ids", snapshot.references(world.getActors()),
                "resource_ids", snapshot.references(world.getResources())
        );

        for (AnalyzedSentence sentence : analyzedSentences) {

            List<Object> conjunctions = new ArrayList<>();

            for (ConjunctionElement c :
                    sentence.getExtractedConjunctions()) {

                conjunctions.add(row(
                        "type", c.getType(),
                        "from", snapshot.reference(c.getFrom()),
                        "to", snapshot.reference(c.getTo())
                ));
            }

            sentenceAnalysis.add(row(
                    "sentence_id", sentence.getBaseSentence().getID(),
                    "action_ids", snapshot.references(
                            sentence.getExtractedActions()),
                    "conjunctions", conjunctions
            ));
        }

        for (Flow flow : world.getFlows()) {
            flows.add(row(
                    "type", flow.getType(),
                    "direction", flow.getDirection(),
                    "single", snapshot.reference(flow.getSingleObject()),
                    "multiple", snapshot.references(
                            flow.getMultipleObjects())
            ));
        }

        Map<String, Object> result = row(
                "schema_version", "0.1",
                "stage", stage,
                "variant", variant,
                "status", "off".equals(variant) ? "skipped" : "success",
                "sentences", sentences,
                "sentence_analysis", sentenceAnalysis,
                "world", worldMembership,
                "elements", snapshot.elements,
                "flows", flows
        );

        String filename = String.format(
                "%02d_%s.json", ++stageCounter, stage);

        Path target = outputDirectory.resolve(filename);

        try (Writer writer = Files.newBufferedWriter(
                target, StandardCharsets.UTF_8)) {

            gson.toJson(result, writer);

            System.out.println("[EXPORTED] " + target);

        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private class Snapshot {

        private final Map<String, Object> elements =
                new LinkedHashMap<>();

        private String reference(SpecifiedElement element) {

            if (element == null) {
                return null;
            }

            String id = getId(element);

            if (elements.containsKey(id)) {
                return id;
            }

            Map<String, Object> data = row(
                    "id", id,
                    "type", element.getClass().getSimpleName(),
                    "name", element.getName(),
                    "sentence_id", element.getOrigin() == null
                            ? null : element.getOrigin().getID(),
                    "word_index", element.getWordIndex()
            );

            // Register before resolving further references.
            // This prevents infinite recursion for cyclic graphs.
            elements.put(id, data);

            if (element instanceof Action) {

                Action action = (Action) element;

                data.putAll(row(
                        "verb", action.getVerb(),
                        "actor_id", reference(action.getActorFrom()),
                        "object_id", reference(action.getObject()),
                        "xcomp_id", reference(action.getXcomp()),
                        "marker", action.getMarker(),
                        "marker_from_pp", action.isMarkerFromPP(),
                        "pre_adv_mod", action.getPreAdvMod(),
                        "prepc", action.getPrepc(),
                        "modifier", action.getMod(),
                        "aux", action.getAux(),
                        "cop", action.getCop(),
                        "particle", action.getPrt(),
                        "negated", action.isNegated(),
                        "link_id", reference(action.getLink()),
                        "link_type", action.getLinkType(),
                        "transient", action.getTransient()
                ));
            }

            if (element instanceof ExtractedObject) {

                ExtractedObject object = (ExtractedObject) element;

                data.putAll(row(
                        "determiner", object.getDeterminer(),
                        "subject_role", object.isSubjectRole(),
                        "needs_resolution", object.needsResolve(),
                        "reference_id", reference(object.getReference())
                ));
            }

            if (element instanceof Actor) {

                Actor actor = (Actor) element;

                data.putAll(row(
                        "meta_actor", actor.isMetaActor(),
                        "unreal", actor.isUnreal(),
                        "passive", actor.getPassive()
                ));
            }

            if (element instanceof Specifier) {

                Specifier specifier = (Specifier) element;

                data.putAll(row(
                        "specifier_type", specifier.getType(),
                        "head_word", specifier.getHeadWord(),
                        "phrase_type", specifier.getPhraseType(),
                        "object_id", reference(specifier.getObject())
                ));
            }

            data.put("specifier_ids",
                    references(element.getSpecifiers()));

            return id;
        }

        private List<String> references(
                Iterable<? extends SpecifiedElement> elements
        ) {
            List<String> result = new ArrayList<>();

            for (SpecifiedElement element : elements) {
                result.add(reference(element));
            }

            return result;
        }
    }

    private static Map<String, Object> row(Object... values) {

        Map<String, Object> result = new LinkedHashMap<>();

        for (int i = 0; i < values.length; i += 2) {
            result.put((String) values[i], values[i + 1]);
        }

        return result;
    }
}
