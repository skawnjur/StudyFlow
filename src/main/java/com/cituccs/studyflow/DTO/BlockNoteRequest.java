package com.cituccs.studyflow.DTO;

import com.cituccs.studyflow.Entity.BlockNote;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class BlockNoteRequest {

    private String content;

    @JsonAlias("isCompleted")
    private boolean completed;

    public BlockNoteRequest() {}

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public boolean isCompleted() {
        return completed;
    }

    public void setCompleted(boolean completed) {
        this.completed = completed;
    }

    public BlockNote toEntity() {
        BlockNote note = new BlockNote();
        note.setContent(this.content);
        note.setCompleted(this.completed);
        return note;
    }
}
