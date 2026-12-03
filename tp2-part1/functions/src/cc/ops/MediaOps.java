package cc.ops;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.function.Supplier;

import cc.db.BlobStore;
import cc.db.BlobStore.MediaData;
import cc.db.FileMediaStore;
import cc.db.MediaStore;
import cc.utils.Hash;
import cc.utils.Result;

public class MediaOps {

	public static final Path MEDIA_DIRECTORY = Path.of("/data/media");
	private static MediaOps instance;

	public static synchronized MediaOps getInstance() {
		if (instance == null)
			instance = new MediaOps(selectStore(MEDIA_DIRECTORY, BlobStore::getInstance));
		return instance;
	}

	private final MediaStore blobs;

	public MediaOps(MediaStore blobs) {
		this.blobs = blobs;
	}

	static MediaStore selectStore(Path directory, Supplier<MediaStore> blobStore) {
		try {
			if (!Files.readAttributes(directory, BasicFileAttributes.class,
					LinkOption.NOFOLLOW_LINKS).isDirectory())
				throw new IllegalStateException("Media mount is not a directory: " + directory);
			return new FileMediaStore(directory);
		} catch (NoSuchFileException e) {
			return blobStore.get();
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot inspect media mount", e);
		}
	}

	/** Content-addressed media: an existing hash is a conflict, never an overwrite. */
	public Result<String> upload(String contentType, byte[] contents) {
		if (contents == null || contents.length == 0)
			return Result.error(400);
		String key = Hash.of(contents);
		String type = contentType == null || contentType.isBlank() ? "application/octet-stream" : contentType;
		return blobs.upload(key, type, contents);
	}

	public Result<MediaData> download(String id) {
		if (!MediaStore.validId(id))
			return Result.error(400);
		return blobs.download(id);
	}
}
