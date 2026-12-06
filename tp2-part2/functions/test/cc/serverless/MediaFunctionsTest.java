package cc.serverless;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.microsoft.azure.functions.HttpRequestMessage;
import com.microsoft.azure.functions.HttpResponseMessage;
import com.microsoft.azure.functions.HttpStatus;
import org.junit.jupiter.api.Test;

import cc.db.MediaStore;
import cc.ops.MediaOps;
import cc.utils.Hash;
import cc.utils.Result;

class MediaFunctionsTest {
	@Test
	void duplicateRetainsIdInConflictBodyForProvidedWorkloads() {
		byte[] contents = { 1, 2, 3 };
		String id = Hash.of(contents);
		MediaStore store = mock(MediaStore.class);
		when(store.upload(id, "image/png", contents)).thenReturn(Result.error(409));
		HttpRequestMessage<?> request = mock(HttpRequestMessage.class);
		HttpResponseMessage.Builder builder = mock(HttpResponseMessage.Builder.class, RETURNS_SELF);
		HttpResponseMessage response = mock(HttpResponseMessage.class);
		when(request.createResponseBuilder(HttpStatus.CONFLICT)).thenReturn(builder);
		when(builder.build()).thenReturn(response);
		assertSame(response, MediaFunctions.uploadResponse(request, contents, "image/png", new MediaOps(store)));
		verify(builder).body(id);
		verify(builder).header("Content-Type", "text/plain");
	}
}
