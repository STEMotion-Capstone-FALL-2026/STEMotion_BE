package com.stemotion.domain.curriculum;

import com.stemotion.core.exception.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/curriculum")
@RequiredArgsConstructor
@Tag(name = "Curriculum", description = "Learning requirements of the 2018 general education programme")
public class CurriculumController {
    private final CurriculumCatalog catalog;

    @GetMapping("/outcomes")
    @Operation(summary = "Find the requirements that teach a piece of knowledge")
    public CurriculumCatalog.SearchResult search(@RequestParam("q") String q) {
        if (q.strip().length() < 2 || q.length() > 120) {
            throw ApiException.badRequest("q must be between 2 and 120 characters");
        }
        return catalog.search(q);
    }
}
