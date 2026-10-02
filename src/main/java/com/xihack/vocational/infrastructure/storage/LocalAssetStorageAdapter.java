package com.xihack.vocational.infrastructure.storage;

import com.xihack.vocational.application.port.out.AssetStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * 本地文件存储适配器。
 *
 * <p>当前阶段用于保存课程、数字人素材和演示文件，后续可替换为对象存储实现。</p>
 */
@Component
public class LocalAssetStorageAdapter implements AssetStorage {

    private final Path root;

    public LocalAssetStorageAdapter(@Value("${app.storage.local-dir}") String localDir) {
        try {
            root = Paths.get(localDir).toAbsolutePath().normalize();
            Files.createDirectories(root);
        } catch (IOException exception) {
            throw new UncheckedIOException("无法创建本地文件目录", exception);
        }
    }

    @Override
    /**
     * 保存上传文件并返回文件元数据。
     *
     * @param file 上传文件
     * @param category 文件分类
     * @return 保存后的文件元数据
     */
    public StoredAsset save(MultipartFile file, String category) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("上传文件不能为空");
        }
        String safeCategory = category == null || category.isBlank() ? "assets" : category;
        String originalName = file.getOriginalFilename() == null
                ? "file"
                : Paths.get(file.getOriginalFilename()).getFileName().toString();
        Path directory = root.resolve(safeCategory).normalize();
        if (!directory.startsWith(root)) {
            throw new IllegalArgumentException("非法文件目录");
        }
        try {
            Files.createDirectories(directory);
            String storedName = UUID.randomUUID() + "-" + originalName;
            Path target = directory.resolve(storedName).normalize();
            if (!target.startsWith(root)) {
                throw new IllegalArgumentException("非法文件名");
            }
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            return new StoredAsset(
                    safeCategory,
                    originalName,
                    storedName,
                    file.getContentType(),
                    file.getSize()
            );
        } catch (IOException exception) {
            throw new UncheckedIOException("文件保存失败", exception);
        }
    }
}
