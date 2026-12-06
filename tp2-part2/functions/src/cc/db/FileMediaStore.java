package cc.db;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.logging.Level;
import java.util.logging.Logger;

import cc.db.BlobStore.MediaData;
import cc.utils.Result;

public final class FileMediaStore implements MediaStore {
	private static final Logger LOGGER = Logger.getLogger(FileMediaStore.class.getName());
	private static final Object PUBLICATION_LOCK = new Object();
	private final Path directory;

	public FileMediaStore(Path directory) {
		this.directory = directory;
	}

	@Override
	public Result<String> upload(String id, String contentType, byte[] contents) {
		if (!MediaStore.validId(id))
			return Result.error(400);
		Path temporary = null;
		try {
			temporary = Files.createTempFile(directory, ".upload-", ".tmp");
			// One file contains metadata and bytes, so both become visible in the same rename.
			try (var output = new DataOutputStream(Files.newOutputStream(temporary))) {
				output.writeUTF(contentType);
				output.write(contents);
			}
			synchronized (PUBLICATION_LOCK) {
				// The OS lock coordinates different JVMs/nodes; SMB byte-range locks must be enabled.
				try (var channel = FileChannel.open(directory.resolve(".publish.lock"),
						StandardOpenOption.CREATE, StandardOpenOption.WRITE);
						var lock = channel.lock()) {
					Path target = directory.resolve(id);
					try {
						Files.readAttributes(target, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
						return Result.error(409);
					} catch (NoSuchFileException absent) {
						Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
						temporary = null;
						return Result.ok(id);
					}
				}
			}
		} catch (IOException e) {
			LOGGER.log(Level.SEVERE, "Unable to publish media " + id, e);
			return Result.error(500);
		} finally {
			if (temporary != null) {
				try {
					Files.deleteIfExists(temporary);
				} catch (IOException e) {
					LOGGER.log(Level.WARNING, "Unable to remove temporary media file", e);
				}
			}
		}
	}

	@Override
	public Result<MediaData> download(String id) {
		if (!MediaStore.validId(id))
			return Result.error(400);
		try (var input = new DataInputStream(Files.newInputStream(directory.resolve(id),
				LinkOption.NOFOLLOW_LINKS))) {
			return Result.ok(new MediaData(input.readUTF(), input.readAllBytes()));
		} catch (NoSuchFileException e) {
			return Result.error(404);
		} catch (IOException e) {
			LOGGER.log(Level.SEVERE, "Unable to read media " + id, e);
			return Result.error(500);
		}
	}
}
