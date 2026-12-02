package com.chaiyanan09.thairag.document;

import com.chaiyanan09.thairag.auth.Viewer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentService service;

    public DocumentController(DocumentService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentResponse> upload(@RequestParam("file") MultipartFile file, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.upload(file, Viewer.from(authentication)));
    }

    @GetMapping
    public List<DocumentResponse> list(Authentication authentication) {
        return service.list(Viewer.from(authentication));
    }

    @GetMapping("/{id}")
    public DocumentResponse get(@PathVariable UUID id, Authentication authentication) {
        return service.get(id, Viewer.from(authentication));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id, Authentication authentication) {
        service.delete(id, Viewer.from(authentication));
        return ResponseEntity.noContent().build();
    }
}
