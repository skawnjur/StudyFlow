package com.cituccs.studyflow.DTO;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class ImportConfirmRequest {

    private boolean replaceExisting = true;
    private List<TimeBlockRequest> blocks;

    public ImportConfirmRequest() {}

    public boolean isReplaceExisting() {
        return replaceExisting;
    }

    public void setReplaceExisting(boolean replaceExisting) {
        this.replaceExisting = replaceExisting;
    }

    public List<TimeBlockRequest> getBlocks() {
        return blocks;
    }

    public void setBlocks(List<TimeBlockRequest> blocks) {
        this.blocks = blocks;
    }
}
