package ctu.project.duricare.care.planning.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.service.FertilizerDoseCalculator.Product;

/** Strong boundary for product/nutrient projections; it never invents a label or amount. */
public final class CarePlanDocuments {
    private CarePlanDocuments() {
    }

    public static ObjectNode object() {
        return CareCommandCodec.JSON.createObjectNode();
    }

    public static Nutrients nutrients(JsonNode node) {
        CareCommandCodec.exact(node, Set.of("N", "P2O5", "K2O"));
        return new Nutrients(decimal(node, "N"), decimal(node, "P2O5"), decimal(node, "K2O"));
    }

    private static BigDecimal decimal(JsonNode node, String key) {
        var value = node.get(key);
        if (!value.isString() || !value.asString().matches("(0|[1-9][0-9]{0,18})(\\.[0-9]{1,16})?")) {
            throw CarePlanFailure.invalid(key);
        }
        return new BigDecimal(value.asString());
    }

    public static ObjectNode nutrients(Nutrients value) {
        return object().put("N", CareValue.plain(value.n())).put("P2O5", CareValue.plain(value.p2o5())).put("K2O",
                CareValue.plain(value.k2o()));
    }

    public static List<Product> products(JsonNode node) {
        if (node == null || !node.isArray() || node.isEmpty() || node.size() > 20) {
            throw CarePlanFailure.invalid("products");
        }
        var result = new ArrayList<Product>();
        var codes = new HashSet<String>();
        for (JsonNode product : node) {
            CareCommandCodec.exact(product, Set.of("productCode", "gramsPerTree", "fractions", "labelEvidence"));
            String code = CareValue.text(product, "productCode", 160);
            if (!codes.add(code)) {
                throw CarePlanFailure.invalid("productCode");
            }
            CareValue.text(product, "labelEvidence", 2000);
            var fractions = product.get("fractions");
            CareCommandCodec.exact(fractions, Set.of("N", "P2O5", "K2O"));
            result.add(new Product(code, CareValue.amount(product, "gramsPerTree"),
                    new Nutrients(CareValue.amount(fractions, "N"), CareValue.amount(fractions, "P2O5"),
                            CareValue.amount(fractions, "K2O"))));
        }
        return List.copyOf(result);
    }

    public static JsonNode row(Map<String, Object> row) {
        ObjectNode node = object();
        row.forEach((key, value) -> {
            if (value == null) {
                node.putNull(key);
            } else if (value instanceof Number || value instanceof java.util.UUID) {
                node.put(key, value.toString());
            } else if (value instanceof Timestamp timestamp) {
                node.put(key, timestamp.toInstant().toString());
            } else if (value instanceof Boolean bool) {
                node.put(key, bool);
            } else if (Set.of("snapshot", "document", "approved_payload", "reservation", "actuals", "contribution")
                    .contains(key)) {
                node.set(key, CareCommandCodec.JSON.readTree(value.toString()));
            } else {
                node.put(key, value.toString());
            }
        });
        return node;
    }
}
