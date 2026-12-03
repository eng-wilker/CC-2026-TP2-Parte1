package cc.db;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import cc.utils.Hash;
import cc.utils.Result;

class FileMediaStoreTest {
	@TempDir Path directory;

	@Test
	void replicasShareBytesAndContentTypeWithoutOverwriting() {
		byte[] contents = { 0, 1, -1, 42 };
		String id = Hash.of(contents);
		FileMediaStore first = new FileMediaStore(directory);
		FileMediaStore second = new FileMediaStore(directory);
		assertEquals(id, first.upload(id, "image/png", contents).value());
		assertArrayEquals(contents, second.download(id).value().contents());
		assertEquals("image/png", second.download(id).value().contentType());
		assertEquals(409, second.upload(id, "image/jpeg", new byte[] { 9 }).error());
		assertArrayEquals(contents, first.download(id).value().contents());
	}

	@Test
	void rejectsPathsAndReturns404ForMissingMedia() {
		FileMediaStore store = new FileMediaStore(directory);
		for (String id : new String[] { "../x", "/etc/passwd", "..\\x", ".publish.lock", "x", "A".repeat(41) }) {
			assertEquals(400, store.download(id).error());
			assertEquals(400, store.upload(id, "image/png", new byte[] { 1 }).error());
		}
		assertEquals(400, store.download(null).error());
		assertEquals(404, store.download(Hash.of("absent")).error());
	}

	@Test
	void concurrentWritersHaveExactlyOneWinnerAndLeaveNoTemporaryFiles() throws Exception {
		byte[] contents = new byte[1024 * 1024];
		contents[contents.length - 1] = 42;
		String id = Hash.of(contents);
		try (var executor = Executors.newFixedThreadPool(8)) {
			var tasks = new ArrayList<Callable<Result<String>>>();
			for (int i = 0; i < 16; i++)
				tasks.add(() -> new FileMediaStore(directory).upload(id, "application/octet-stream", contents));
			int successes = 0;
			for (var future : executor.invokeAll(tasks)) {
				Result<String> result = future.get();
				if (result.isOK()) successes++;
				else assertEquals(409, result.error());
			}
			assertEquals(1, successes);
		}
		assertArrayEquals(contents, new FileMediaStore(directory).download(id).value().contents());
		try (var files = Files.list(directory)) {
			assertFalse(files.anyMatch(path -> path.toString().endsWith(".tmp")));
		}
	}

	@Test
	void readersSeeEitherMissingOrTheCompleteFile() throws Exception {
		byte[] contents = new byte[8 * 1024 * 1024];
		contents[contents.length - 1] = 42;
		String id = Hash.of(contents);
		FileMediaStore store = new FileMediaStore(directory);
		try (var executor = Executors.newSingleThreadExecutor()) {
			var writer = executor.submit(() -> store.upload(id, "image/png", contents));
			do {
				var read = store.download(id);
				if (read.isOK()) {
					assertArrayEquals(contents, read.value().contents());
					assertEquals("image/png", read.value().contentType());
				} else {
					assertEquals(404, read.error());
				}
			} while (!writer.isDone());
			assertTrue(writer.get().isOK());
		}
		assertArrayEquals(contents, store.download(id).value().contents());
	}

	@Test
	void separateProcessesCoordinatePublication() throws Exception {
		String executable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
		String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
		var children = new ArrayList<Process>();
		try {
			for (int i = 0; i < 4; i++)
				children.add(new ProcessBuilder(executable, "-cp", classpath, MediaWriterProcess.class.getName(),
						directory.toString(), Integer.toString(i)).redirectError(ProcessBuilder.Redirect.INHERIT).start());
			long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
			for (int i = 0; i < 4; i++) {
				while (!Files.exists(directory.resolve(i + ".ready"))) {
					assertTrue(System.nanoTime() < deadline, "Child JVM did not become ready");
					Thread.sleep(10);
				}
			}
			Files.createFile(directory.resolve("start"));
			int winners = 0;
			for (Process child : children) {
				assertTrue(child.waitFor(30, java.util.concurrent.TimeUnit.SECONDS), "Child JVM timed out");
				assertEquals(0, child.exitValue());
				String status = new String(child.getInputStream().readAllBytes()).trim();
				if ("200".equals(status)) winners++;
				else assertEquals("409", status);
			}
			assertEquals(1, winners);
		} finally {
			for (Process child : children)
				if (child.isAlive()) child.destroyForcibly();
		}
	}

	@Test
	void neverCreatesMissingMountAndReportsCorruption() throws Exception {
		Path missing = directory.resolve("missing");
		FileMediaStore store = new FileMediaStore(missing);
		assertEquals(500, store.upload(Hash.of("data"), "image/png", new byte[] { 1 }).error());
		assertFalse(Files.exists(missing));
		String id = Hash.of("corrupt");
		Files.write(directory.resolve(id), new byte[] { 0 });
		assertEquals(500, new FileMediaStore(directory).download(id).error());
	}
}
