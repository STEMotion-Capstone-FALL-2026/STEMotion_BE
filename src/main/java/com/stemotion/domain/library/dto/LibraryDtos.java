package com.stemotion.domain.library.dto;

import com.stemotion.core.enums.StemEnums.StemSubject;

import java.time.LocalDateTime;

public final class LibraryDtos {

    private LibraryDtos() {}

    /** A published clip as the internal library lists it. */
    public record LibraryItem(
        String id,
        String title,
        StemSubject subject,
        String gradeLevel,
        Integer totalDurationSeconds,
        Integer sceneCount,
        String ownerName,
        String workspaceName,
        /** Direct MP4 link for download. */
        String videoUrl,
        /** Ready-to-paste iframe for Canvas/Moodle. */
        String embedCode,
        String youtubeUrl,
        LocalDateTime publishedAt,
        String verificationStatus,
        String snapshotId,
        com.fasterxml.jackson.databind.JsonNode learningCard,
        /** Name, size, length and picture of the MP4, shown before it is downloaded. */
        com.stemotion.domain.production.dto.ProductionDtos.ClipFile file
    ) {
        public LibraryItem withFile(com.stemotion.domain.production.dto.ProductionDtos.ClipFile clipFile) {
            return new LibraryItem(id, title, subject, gradeLevel, totalDurationSeconds, sceneCount, ownerName, workspaceName,
                videoUrl, embedCode, youtubeUrl, publishedAt, verificationStatus, snapshotId, learningCard, clipFile);
        }
        public LibraryItem(String id,String title,StemSubject subject,String gradeLevel,Integer totalDurationSeconds,Integer sceneCount,String ownerName,String workspaceName,String videoUrl,String embedCode,String youtubeUrl,LocalDateTime publishedAt){
            this(id,title,subject,gradeLevel,totalDurationSeconds,sceneCount,ownerName,workspaceName,videoUrl,embedCode,youtubeUrl,publishedAt,"LEGACY_UNMAPPED",null,null,null);
        }
        public LibraryItem(String id,String title,StemSubject subject,String gradeLevel,Integer totalDurationSeconds,Integer sceneCount,String ownerName,String workspaceName,String videoUrl,String embedCode,String youtubeUrl,LocalDateTime publishedAt,String verificationStatus,String snapshotId){this(id,title,subject,gradeLevel,totalDurationSeconds,sceneCount,ownerName,workspaceName,videoUrl,embedCode,youtubeUrl,publishedAt,verificationStatus,snapshotId,null,null);}
    }
}
