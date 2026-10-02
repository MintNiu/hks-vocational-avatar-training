package com.xihack.vocational.application.port.out;

import org.springframework.web.multipart.MultipartFile;

public interface AssetStorage {

    StoredAsset save(MultipartFile file, String category);

    record StoredAsset(
            String category,
            String originalName,
            String storedName,
            String contentType,
            long size
    ) {
    }
}
