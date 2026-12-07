
package com.cituccs.studyflow.Repository;

import com.cituccs.studyflow.Entity.BlockNote;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BlockNoteRepository extends JpaRepository<BlockNote, Integer> {
    List<BlockNote> findByBlockID(int blockID);
}