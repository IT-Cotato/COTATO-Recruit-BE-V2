package com.cotato.recruit.domain.file.entity;

import com.cotato.recruit.global.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 저장소(GCS)에 올린 파일의 기록. 파일 내용은 저장소에 있고 여기에는 위치와 속성만 둔다.
 */
@Getter
@Entity
@Table(name = "stored_files")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StoredFile extends BaseEntity {

    // 식별자 (자동 증가)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 저장소 안의 위치
    @Column(name = "object_key", nullable = false, unique = true, length = 500)
    private String objectKey;

    // 올린 파일 이름
    @Column(name = "original_name", nullable = false, length = 255)
    private String originalName;

    // 파일 형식 (예: image/png)
    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    // 용량 (바이트)
    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    // PDF 페이지 수
    @Column(name = "page_count")
    private Integer pageCount;

    // 누구나 볼 수 있는 파일인지
    @Column(name = "public_access", nullable = false)
    private boolean publicAccess;

    // 올린 회원 ID
    @Column(name = "uploaded_by", nullable = false)
    private Long uploadedBy;
}
