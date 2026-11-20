package com.hermeschesscoach.dto;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.deser.std.StdDeserializer;

public record GameReviewRequest(
        @JsonDeserialize(using = PgnDeserializer.class)
        String pgn,
        @JsonDeserialize(using = DepthDeserializer.class)
        Integer depth
) {
    // Keep strict types local to this API rather than changing the global mapper.
    public static class PgnDeserializer extends StdDeserializer<String> {
        public PgnDeserializer() {
            super(String.class);
        }

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) {
            if (parser.currentToken() != JsonToken.VALUE_STRING) {
                return context.reportInputMismatch(String.class, "PGN must be a string");
            }
            return parser.getString();
        }
    }

    public static class DepthDeserializer extends StdDeserializer<Integer> {
        public DepthDeserializer() {
            super(Integer.class);
        }

        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) {
            if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT) {
                return context.reportInputMismatch(Integer.class, "Depth must be an integer");
            }
            return parser.getIntValue();
        }
    }
}
