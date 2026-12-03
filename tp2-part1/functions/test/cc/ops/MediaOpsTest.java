package cc.ops;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import cc.db.BlobStore;
import cc.db.BlobStore.MediaData;
import cc.utils.Hash;
import cc.utils.Result;

class MediaOpsTest {
	@TempDir Path directory;

	@Test
	void choosesMountedFilesOrBlobWithoutCreatingDirectory() throws Exception {
		BlobStore blob = mock(BlobStore.class);
		Path missing = directory.resolve("absent");
		assertSame(blob, MediaOps.selectStore(missing, () -> blob));
		assertFalse(Files.exists(missing));
		assertInstanceOf(cc.db.FileMediaStore.class,
				MediaOps.selectStore(directory, () -> { throw new AssertionError("Blob must not initialize"); }));
		Path regularFile = Files.createFile(directory.resolve("not-a-directory"));
		assertThrows(IllegalStateException.class, () -> MediaOps.selectStore(regularFile, () -> blob));
	}

	@Test
	void rejectsInvalidIdsBeforeAccessingEitherStore() {
		BlobStore store = mock(BlobStore.class);
		assertEquals(400, new MediaOps(store).download("../x").error());
		verifyNoInteractions(store);
	}
	@Test
	void rejectsEmptyContent() {
		BlobStore store = mock(BlobStore.class);
		MediaOps ops = new MediaOps(store);
		assertEquals(400, ops.upload(null, new byte[0]).error());
		verifyNoInteractions(store);
	}

	@Test
	void uploadsUsingExistingHashAndDefaultContentType() {
		BlobStore store = mock(BlobStore.class);
		byte[] contents = { 1, 2, 3 };
		String id = Hash.of(contents);
		when(store.upload(eq(id), eq("application/octet-stream"), any(byte[].class))).thenReturn(Result.ok(id));
		MediaOps ops = new MediaOps(store);
		assertEquals(id, ops.upload(null, contents).value());
		assertEquals(id, ops.upload(null, contents).value());
		verify(store, times(2)).upload(id, "application/octet-stream", contents);
	}

	@Test
	void downloadPreservesBytesAndContentType() {
		BlobStore store = mock(BlobStore.class);
		byte[] contents = { 0, 1, -1, 5 };
		String id = Hash.of(contents);
		when(store.download(id)).thenReturn(Result.ok(new MediaData("image/png", contents)));
		MediaData image = new MediaOps(store).download(id).value();
		assertArrayEquals(contents, image.contents());
		assertEquals(Hash.of(contents), Hash.of(image.contents()));
		assertEquals("image/png", image.contentType());
	}
}