package com.cituccs.studyflow.Entity;

import jakarta.persistence.*;

@Entity
@Table(
        name = "block_note",
        indexes = {
                @Index(name = "idx_block_note_block_id", columnList = "block_id")
        }
)
public class BlockNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int noteID;

    @Column(name = "block_id", nullable = false)
    private int blockID;

    private String content;
    private boolean isCompleted;

    public BlockNote() {}

    public int getNoteID() {
        return noteID;
    }

    public void setNoteID(int noteID) {
        this.noteID = noteID;
    }

    public int getBlockID() {
        return blockID;
    }

    public void setBlockID(int blockID) {
        this.blockID = blockID;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public boolean isCompleted() {
        return isCompleted;
    }

    public void setCompleted(boolean completed) {
        isCompleted = completed;
    }

}
