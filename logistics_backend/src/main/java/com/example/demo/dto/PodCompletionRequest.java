package com.example.demo.dto;

import jakarta.validation.constraints.Size;

public class PodCompletionRequest {

    @Size(max = 500, message = "Pod notes must be <= 500 characters")
    private String podNotes;

    private Long version;

    public PodCompletionRequest() {
    }

    public String getPodNotes() { return podNotes; }
    public void setPodNotes(String podNotes) { this.podNotes = podNotes; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
}
