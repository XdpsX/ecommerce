package com.ecommerce.api.variantoption.application.model;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.text.TextNormalization;
import com.ecommerce.api.variantoption.domain.VariantOptionCodePolicy;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;

import tools.jackson.databind.JsonNode;

public abstract class VariantOptionCodeRequest {
    @NotNull
    @CodePointLength(min = 1, max = VariantOptionCodePolicy.NAME_LENGTH)
    private String name;

    private Status status = Status.INACTIVE;

    private String code;
    private boolean codePresent;

    @JsonAnySetter
    public void rejectUnknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported request field.");
    }

    @JsonProperty("name")
    @JsonSetter("name")
    public void setName(String name) {
        this.name = TextNormalization.trimAndNormalizeNfc(name);
    }

    @JsonProperty("status")
    @JsonSetter("status")
    public void setStatus(Status status) {
        this.status = status == null ? Status.INACTIVE : status;
    }

    @JsonProperty("code")
    @JsonSetter("code")
    public void setCode(JsonNode code) {
        codePresent = true;
        if (code == null || code.isNull()) {
            this.code = null;
            return;
        }
        if (!code.isString()) {
            throw new IllegalArgumentException("The code field must be a JSON string.");
        }
        this.code = code.stringValue();
    }

    public String code() {
        return code;
    }

    public String name() {
        return name;
    }

    public Status status() {
        return status;
    }

    public boolean codePresent() {
        return codePresent;
    }

    @AssertTrue(message = "must be a valid code")
    @JsonIgnore
    public boolean isCodeValid() {
        return !codePresent || VariantOptionCodePolicy.valid(code);
    }

    @AssertTrue(message = "must contain valid Unicode code points")
    @JsonIgnore
    public boolean isNameUnicodeWellFormed() {
        return VariantOptionCodePolicy.wellFormedUnicode(name);
    }
}
