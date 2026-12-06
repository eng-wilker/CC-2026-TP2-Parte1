package cc.db;

import java.nio.file.Files;
import java.nio.file.Path;

import cc.utils.Hash;

public class MediaWriterProcess {
	public static void main(String[] args) throws Exception {
		Path directory = Path.of(args[0]);
		Files.createFile(directory.resolve(args[1] + ".ready"));
		long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
		while (!Files.exists(directory.resolve("start"))) {
			if (System.nanoTime() > deadline)
				throw new IllegalStateException("Start signal timed out");
			Thread.sleep(10);
		}
		byte[] contents = new byte[1024 * 1024];
		var result = new FileMediaStore(directory).upload(Hash.of(contents), "application/octet-stream", contents);
		System.out.println(result.isOK() ? 200 : result.error());
	}
}
