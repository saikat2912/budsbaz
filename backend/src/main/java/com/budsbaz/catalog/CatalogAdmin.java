package com.budsbaz.catalog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.budsbaz.platform.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Catalog maintenance used by the admin panel. Brands are seeded by migration; families, models
 * and model numbers are entered here after verification — never guessed.
 */
@Service
public class CatalogAdmin {

    public static final List<String> LANGUAGES = List.of("en", "hi", "kn");

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;

    public CatalogAdmin(JdbcClient jdbc, ObjectMapper json, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.json = json;
        this.events = events;
    }

    public record BrandSummary(UUID id, String name, String slug, int families, int models) {
    }

    public record ModelSummary(UUID id, String name, String generation, String variant,
                               CompatConfidence confidence, UUID mergedInto) {

        public String label() {
            StringBuilder label = new StringBuilder(name);
            if (generation != null && !generation.isBlank()) {
                label.append(" · ").append(generation);
            }
            if (variant != null && !variant.isBlank()) {
                label.append(" · ").append(variant);
            }
            return label.toString();
        }
    }

    public record FamilySummary(UUID id, String name, List<ModelSummary> models) {
    }

    public record BrandDetail(UUID id, String name, List<FamilySummary> families) {
    }

    public record ModelNumber(UUID id, String modelNumber) {
    }

    public record ModelDetail(UUID id, UUID brandId, String brandName, UUID familyId, String familyName,
                              String name, String generation, String variant, CompatConfidence confidence,
                              Set<PartType> availableParts, Map<String, List<String>> pairingSteps,
                              String photoUrl, UUID mergedInto, List<ModelNumber> modelNumbers) {

        public String stepsText(String language) {
            return String.join("\n", pairingSteps.getOrDefault(language, List.of()));
        }

        public boolean hasPart(PartType part) {
            return availableParts.contains(part);
        }
    }

    public record ModelUpdate(String name, String generation, String variant, CompatConfidence confidence,
                              Set<PartType> availableParts, Map<String, List<String>> pairingSteps, String photoUrl) {
    }

    public record CatalogStats(int brands, int families, int models, Map<CompatConfidence, Integer> modelsByConfidence) {
    }

    // --- Reads ---------------------------------------------------------------------------

    public List<BrandSummary> brands() {
        return jdbc.sql("""
                        select b.id, b.name, b.slug,
                               (select count(*) from product_families f where f.brand_id = b.id) as families,
                               (select count(*) from models m join product_families f on f.id = m.family_id
                                 where f.brand_id = b.id and m.merged_into is null) as models
                        from brands b order by b.name
                        """)
                .query((rs, n) -> new BrandSummary(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("slug"), rs.getInt("families"), rs.getInt("models")))
                .list();
    }

    public BrandDetail brand(UUID brandId) {
        String brandName = jdbc.sql("select name from brands where id = :id").param("id", brandId)
                .query((rs, n) -> rs.getString("name")).optional()
                .orElseThrow(() -> notFound("catalog.brand_not_found", "Brand not found"));
        Map<UUID, FamilySummary> families = new LinkedHashMap<>();
        jdbc.sql("select id, name from product_families where brand_id = :id order by name")
                .param("id", brandId)
                .query((rs, n) -> new FamilySummary(rs.getObject("id", UUID.class), rs.getString("name"), new ArrayList<>()))
                .list()
                .forEach(f -> families.put(f.id(), f));
        jdbc.sql("""
                        select m.id, m.family_id, m.name, m.generation, m.variant,
                               m.confidence::text as confidence, m.merged_into
                        from models m join product_families f on f.id = m.family_id
                        where f.brand_id = :id
                        order by m.name, m.generation nulls first, m.variant nulls first
                        """)
                .param("id", brandId)
                .query((rs, n) -> Map.entry(rs.getObject("family_id", UUID.class), new ModelSummary(
                        rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("generation"),
                        rs.getString("variant"), CompatConfidence.valueOf(rs.getString("confidence")),
                        rs.getObject("merged_into", UUID.class))))
                .list()
                .forEach(e -> families.get(e.getKey()).models().add(e.getValue()));
        return new BrandDetail(brandId, brandName, List.copyOf(families.values()));
    }

    public List<ModelSummary> activeModelsOfBrand(UUID brandId) {
        return brand(brandId).families().stream()
                .flatMap(f -> f.models().stream())
                .filter(m -> m.mergedInto() == null)
                .toList();
    }

    public ModelDetail model(UUID modelId) {
        record Row(UUID id, UUID brandId, String brandName, UUID familyId, String familyName, String name,
                   String generation, String variant, String confidence, String parts, String steps,
                   String photoUrl, UUID mergedInto) {
        }
        Row row = jdbc.sql("""
                        select m.id, b.id as brand_id, b.name as brand_name, f.id as family_id, f.name as family_name,
                               m.name, m.generation, m.variant, m.confidence::text as confidence,
                               array_to_string(m.available_parts, ',') as parts,
                               m.pairing_steps::text as steps, m.photo_url, m.merged_into
                        from models m
                        join product_families f on f.id = m.family_id
                        join brands b on b.id = f.brand_id
                        where m.id = :id
                        """)
                .param("id", modelId)
                .query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("brand_id", UUID.class),
                        rs.getString("brand_name"), rs.getObject("family_id", UUID.class), rs.getString("family_name"),
                        rs.getString("name"), rs.getString("generation"), rs.getString("variant"),
                        rs.getString("confidence"), rs.getString("parts"), rs.getString("steps"),
                        rs.getString("photo_url"), rs.getObject("merged_into", UUID.class)))
                .optional()
                .orElseThrow(() -> notFound("catalog.model_not_found", "Model not found"));

        Set<PartType> parts = row.parts() == null || row.parts().isBlank() ? EnumSet.noneOf(PartType.class)
                : Arrays.stream(row.parts().split(",")).map(PartType::valueOf)
                        .collect(Collectors.toCollection(() -> EnumSet.noneOf(PartType.class)));
        List<ModelNumber> numbers = jdbc.sql("select id, model_number from model_numbers where model_id = :id order by model_number")
                .param("id", modelId)
                .query((rs, n) -> new ModelNumber(rs.getObject("id", UUID.class), rs.getString("model_number")))
                .list();
        return new ModelDetail(row.id(), row.brandId(), row.brandName(), row.familyId(), row.familyName(),
                row.name(), row.generation(), row.variant(), CompatConfidence.valueOf(row.confidence()),
                parts, readSteps(row.steps()), row.photoUrl(), row.mergedInto(), numbers);
    }

    public CatalogStats stats() {
        int brands = count("select count(*) from brands");
        int families = count("select count(*) from product_families");
        int models = count("select count(*) from models where merged_into is null");
        Map<CompatConfidence, Integer> byConfidence = new EnumMap<>(CompatConfidence.class);
        for (CompatConfidence c : CompatConfidence.values()) {
            byConfidence.put(c, 0);
        }
        jdbc.sql("select confidence::text as c, count(*) as n from models where merged_into is null group by confidence")
                .query((rs, n) -> Map.entry(CompatConfidence.valueOf(rs.getString("c")), rs.getInt("n")))
                .list()
                .forEach(e -> byConfidence.put(e.getKey(), e.getValue()));
        return new CatalogStats(brands, families, models, byConfidence);
    }

    // --- Writes --------------------------------------------------------------------------

    @Transactional
    public UUID createFamily(UUID brandId, String name) {
        String clean = requireText(name, 60, "catalog.family_name_invalid", "Family name");
        brand(brandId);
        try {
            return jdbc.sql("insert into product_families (brand_id, name) values (:b, :n) returning id")
                    .param("b", brandId).param("n", clean)
                    .query((rs, n) -> rs.getObject("id", UUID.class)).single();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "catalog.family_exists", "This brand already has a family with that name");
        }
    }

    @Transactional
    public UUID createModel(UUID familyId, String name, String generation, String variant) {
        String clean = requireText(name, 80, "catalog.model_name_invalid", "Model name");
        boolean familyExists = jdbc.sql("select count(*) from product_families where id = :id")
                .param("id", familyId).query((rs, n) -> rs.getInt(1)).single() > 0;
        if (!familyExists) {
            throw notFound("catalog.family_not_found", "Family not found");
        }
        return jdbc.sql("""
                        insert into models (family_id, name, generation, variant)
                        values (:f, :n, :g, :v) returning id
                        """)
                .param("f", familyId).param("n", clean)
                .param("g", optionalText(generation, 40)).param("v", optionalText(variant, 60))
                .query((rs, n) -> rs.getObject("id", UUID.class)).single();
    }

    @Transactional
    public void updateModel(UUID modelId, ModelUpdate update) {
        ModelDetail current = model(modelId);
        if (current.mergedInto() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "catalog.model_merged", "Merged models can't be edited");
        }
        String name = requireText(update.name(), 80, "catalog.model_name_invalid", "Model name");
        Set<PartType> parts = update.availableParts() == null ? Set.of() : update.availableParts();
        String partsCsv = parts.stream().map(PartType::name).sorted().collect(Collectors.joining(","));
        jdbc.sql("""
                        update models set
                            name = :name, generation = :generation, variant = :variant,
                            confidence = cast(:confidence as compat_confidence),
                            available_parts = cast(string_to_array(:parts, ',') as part_type[]),
                            pairing_steps = cast(:steps as jsonb),
                            photo_url = :photo,
                            updated_at = now()
                        where id = :id
                        """)
                .param("name", name)
                .param("generation", optionalText(update.generation(), 40))
                .param("variant", optionalText(update.variant(), 60))
                .param("confidence", (update.confidence() == null ? CompatConfidence.UNVERIFIED : update.confidence()).name())
                .param("parts", partsCsv)
                .param("steps", writeSteps(update.pairingSteps()))
                .param("photo", optionalText(update.photoUrl(), 500))
                .param("id", modelId)
                .update();
    }

    @Transactional
    public UUID addModelNumber(UUID modelId, String modelNumber) {
        String clean = requireText(modelNumber, 40, "catalog.model_number_invalid", "Model number").toUpperCase();
        ModelDetail model = model(modelId);
        if (model.mergedInto() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "catalog.model_merged", "Merged models can't be edited");
        }
        try {
            return jdbc.sql("insert into model_numbers (model_id, model_number) values (:m, :n) returning id")
                    .param("m", modelId).param("n", clean)
                    .query((rs, n) -> rs.getObject("id", UUID.class)).single();
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "catalog.model_number_exists", "That model number is already assigned");
        }
    }

    @Transactional
    public void removeModelNumber(UUID modelId, UUID modelNumberId) {
        jdbc.sql("delete from model_numbers where id = :id and model_id = :m")
                .param("id", modelNumberId).param("m", modelId).update();
    }

    /** Marks {@code fromId} as a duplicate of {@code intoId} and moves its model numbers across. */
    @Transactional
    public void merge(UUID fromId, UUID intoId) {
        if (fromId.equals(intoId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "catalog.merge_into_self", "A model can't be merged into itself");
        }
        ModelDetail from = model(fromId);
        ModelDetail into = model(intoId);
        if (from.mergedInto() != null || into.mergedInto() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "catalog.model_merged", "One of these models is already merged");
        }
        if (!from.brandId().equals(into.brandId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "catalog.merge_across_brands", "Models must belong to the same brand");
        }
        jdbc.sql("update model_numbers set model_id = :into, updated_at = now() where model_id = :from")
                .param("into", intoId).param("from", fromId).update();
        jdbc.sql("delete from model_compatibility where model_a = :from or model_b = :from")
                .param("from", fromId).update();
        jdbc.sql("update models set merged_into = :into, updated_at = now() where id = :from")
                .param("into", intoId).param("from", fromId).update();
        events.publishEvent(new ModelsMerged(fromId, intoId));
    }

    // --- Helpers -------------------------------------------------------------------------

    private int count(String sql) {
        return jdbc.sql(sql).query((rs, n) -> rs.getInt(1)).single();
    }

    private Map<String, List<String>> readSteps(String text) {
        if (text == null || text.isBlank()) {
            return Map.of();
        }
        try {
            return json.readValue(text, new TypeReference<Map<String, List<String>>>() {
            });
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    private String writeSteps(Map<String, List<String>> steps) {
        Map<String, List<String>> clean = new LinkedHashMap<>();
        if (steps != null) {
            for (String language : LANGUAGES) {
                List<String> lines = Optional.ofNullable(steps.get(language)).orElse(List.of()).stream()
                        .map(String::strip).filter(s -> !s.isEmpty()).toList();
                if (lines.size() > 15 || lines.stream().anyMatch(s -> s.length() > 300)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "catalog.pairing_steps_invalid",
                            "Up to 15 steps per language, 300 characters each");
                }
                if (!lines.isEmpty()) {
                    clean.put(language, lines);
                }
            }
        }
        try {
            return json.writeValueAsString(clean);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String requireText(String value, int max, String code, String label) {
        String clean = value == null ? "" : value.strip();
        if (clean.isEmpty() || clean.length() > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST, code, label + " must be 1 to " + max + " characters");
        }
        return clean;
    }

    private static String optionalText(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String clean = value.strip();
        return clean.length() > max ? clean.substring(0, max) : clean;
    }

    private static ApiException notFound(String code, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, code, message);
    }
}
