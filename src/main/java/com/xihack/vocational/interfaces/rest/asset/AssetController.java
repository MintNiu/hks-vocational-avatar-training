package com.xihack.vocational.interfaces.rest.asset;

import com.xihack.vocational.application.port.out.AssetStorage;
import com.xihack.vocational.common.ApiResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 素材上传 REST 适配器。
 */
@RestController
@RequestMapping("/api/v1/assets")
public class AssetController {

    private final AssetStorage assetStorage;

    public AssetController(AssetStorage assetStorage) {
        this.assetStorage = assetStorage;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    /**
     * 上传课程或数字人素材。
     *
     * @param file 上传文件
     * @param category 文件分类
     * @return 文件元数据
     */
    public ApiResponse<AssetUploadResponse> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "assets") String category
    ) {
        AssetStorage.StoredAsset storedAsset = assetStorage.save(file, category);
        return ApiResponse.ok(new AssetUploadResponse(
                storedAsset.category(),
                storedAsset.originalName(),
                storedAsset.storedName(),
                storedAsset.contentType(),
                storedAsset.size()
        ));
    }

    public record AssetUploadResponse(
            String category,
            String originalName,
            String storedName,
            String contentType,
            long size
    ) {
    }
}
