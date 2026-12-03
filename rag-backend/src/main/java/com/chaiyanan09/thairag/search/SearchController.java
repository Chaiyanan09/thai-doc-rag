package com.chaiyanan09.thairag.search;

import com.chaiyanan09.thairag.auth.Viewer;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
public class SearchController {

    private final SearchService service;

    public SearchController(SearchService service) {
        this.service = service;
    }

    /**
     * ตัวอย่าง: GET /api/search?q=ลาพักการศึกษา&limit=5
     * ค้นเฉพาะบางไฟล์: เพิ่ม &documentIds=<uuid>&documentIds=<uuid> (eval ใช้ให้ค้นเฉพาะเอกสารของชุดคำถาม)
     * ลองวิธีค้นอื่นโดยไม่ต้องแก้ค่าตั้ง: &mode=vector|hybrid|rrf&keywordSlots=1 (rrf ใช้ &keywordWeight=0.5&rrfK=60)
     * (eval/sweep_search.py ใช้)
     */
    @GetMapping("/api/search")
    public SearchResponse search(@RequestParam("q") String q,
                                 @RequestParam(name = "limit", defaultValue = "5") int limit,
                                 @RequestParam(name = "documentIds", required = false) List<UUID> documentIds,
                                 @RequestParam(name = "mode", required = false) String mode,
                                 @RequestParam(name = "keywordWeight", required = false) Double keywordWeight,
                                 @RequestParam(name = "rrfK", required = false) Integer rrfK,
                                 @RequestParam(name = "keywordSlots", required = false) Integer keywordSlots,
                                 Authentication authentication) {
        return service.search(q, limit, documentIds, Viewer.from(authentication), mode, keywordWeight, rrfK,
                keywordSlots);
    }
}
