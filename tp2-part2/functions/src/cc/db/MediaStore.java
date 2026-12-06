package cc.db;

import cc.db.BlobStore.MediaData;
import cc.utils.Result;

public interface MediaStore {
	Result<String> upload(String id, String contentType, byte[] contents);
	Result<MediaData> download(String id);

	static boolean validId(String id) {
		// Hash.of uses uppercase SHA-1 hex, padded to at least 16 characters.
		return id != null && id.matches("[0-9A-F]{16,40}");
	}
}
