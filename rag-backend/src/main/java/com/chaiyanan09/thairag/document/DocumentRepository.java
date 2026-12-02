package com.chaiyanan09.thairag.document;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    /** เอกสารกลาง + เอกสารของผู้ใช้คนนี้ ใหม่สุดก่อน */
    @Query("select d from Document d where d.ownerId is null or d.ownerId = :owner order by d.createdAt desc")
    List<Document> findVisibleTo(@Param("owner") UUID owner);

    List<Document> findByOwnerIdIsNullOrderByCreatedAtDesc();

    Optional<Document> findFirstByContentHashAndStatusAndOwnerIdOrderByCreatedAtDesc(
            String contentHash, DocumentStatus status, UUID ownerId);

    Optional<Document> findFirstByContentHashAndStatusAndOwnerIdIsNullOrderByCreatedAtDesc(
            String contentHash, DocumentStatus status);
}
