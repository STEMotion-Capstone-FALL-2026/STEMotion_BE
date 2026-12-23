package com.stemotion.domain.script.workbook;

import com.stemotion.domain.script.dto.ScriptDtos.SceneChange;
import com.stemotion.domain.stem.StemDtos.Finding;

import java.util.List;

public final class WorkbookDtos {

    private WorkbookDtos() {}

    /** One line of the STEM brief as a person reads it, before and after the import; null when it does not exist. */
    public record BriefChange(String label, String before, String after) {}

    /**
     * What a workbook does to the project. The preview runs the very same steps as the import and then
     * undoes them, so what is shown is what will happen.
     *
     * @param errors         where and what to correct; while there is one, nothing can be applied
     * @param warnings       worth a look, but they do not stop the import
     * @param stemMissing    what the STEM brief still lacks after the import, for the submission check
     * @param scriptRevision revision of the draft the changes were computed against (the new one once applied)
     * @param briefRevision  the same for the STEM brief; null when there is none
     */
    public record ImportResult(
        boolean applied,
        List<String> errors,
        List<String> warnings,
        int sceneCount,
        Integer totalDurationSeconds,
        List<SceneChange> sceneChanges,
        List<BriefChange> briefChanges,
        List<Finding> stemMissing,
        Integer scriptRevision,
        Integer briefRevision
    ) {}
}
