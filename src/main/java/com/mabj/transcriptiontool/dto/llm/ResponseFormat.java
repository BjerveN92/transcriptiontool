package com.mabj.transcriptiontool.dto.llm;

import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;

public record ResponseFormat(String type, @JsonProperty("json_schema") JsonSchema jsonSchema) {

    public record JsonSchema(String name, boolean strict, JsonNode schema) {}

    public static ResponseFormat strictJsonSchema(String name, JsonNode schema) {
        return new ResponseFormat("json_schema", new JsonSchema(name, true, schema));
    }
}
