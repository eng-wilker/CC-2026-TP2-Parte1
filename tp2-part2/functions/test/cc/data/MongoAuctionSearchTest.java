package cc.data;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;

import com.mongodb.MongoException;

import cc.db.MongoDBLayer;

class MongoAuctionSearchTest {
	@Test
	void reportsSearchBackendOutageAsServiceUnavailable() {
		MongoDBLayer database = mock(MongoDBLayer.class);
		when(database.searchAuctionIds("camera", 0, 10)).thenThrow(new MongoException("mongot unavailable"));

		assertEquals(503, new MongoAuctionSearch(database).search("camera", 0, 10).error());
	}
}
