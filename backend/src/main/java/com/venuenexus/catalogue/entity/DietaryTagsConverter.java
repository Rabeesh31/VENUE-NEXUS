package com.venuenexus.catalogue.entity;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.io.IOException;
import java.util.List;

/** Stores dietary tags as portable JSON text while keeping the Java API strongly typed. */
@Converter
public class DietaryTagsConverter implements AttributeConverter<List<String>, String> {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> TAG_LIST = new TypeReference<>() { };

    @Override
    public String convertToDatabaseColumn(List<String> tags) {
        try {
            return MAPPER.writeValueAsString(tags == null ? List.of() : tags);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not encode dietary tags", exception);
        }
    }

    @Override
    public List<String> convertToEntityAttribute(String value) {
        if (value == null || value.isBlank()) return List.of();
        try {
            return List.copyOf(MAPPER.readValue(value, TAG_LIST));
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not decode dietary tags", exception);
        }
    }
}
