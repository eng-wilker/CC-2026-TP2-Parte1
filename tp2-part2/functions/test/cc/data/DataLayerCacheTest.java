package cc.data;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;

import cc.db.MongoDBLayer;
import cc.utils.Result;

class DataLayerCacheTest {
	@Test
	void usesCachedObjectForOrdinaryReads() {
		MongoDBLayer mongo = mock(MongoDBLayer.class);
		RedisCache cache = mock(RedisCache.class);
		AuctionDAO cached = new AuctionDAO();
		cached.setId("auction");
		when(cache.getObject("auction", AuctionDAO.class)).thenReturn(cached);

		Result<AuctionDAO> result = new DataLayer(mongo, cache).getObjById("auction", AuctionDAO.class);

		assertSame(cached, result.value());
		verifyNoInteractions(mongo);
	}

	@Test
	void checksSessionsFromCacheForAuthentication() {
		MongoDBLayer mongo = mock(MongoDBLayer.class);
		RedisCache cache = mock(RedisCache.class);
		SessionDAO cached = new SessionDAO("session", "user");
		when(cache.getObject("session", SessionDAO.class)).thenReturn(cached);

		Result<Session> result = new DataLayer(mongo, cache).checkSession("session", "user");

		assertTrue(result.isOK());
		assertEquals("user", result.value().getUser());
		verifyNoInteractions(mongo);
	}

	@Test
	void fetchesFreshAuctionAndEtagForUpdatesEvenWhenCached() {
		MongoDBLayer mongo = mock(MongoDBLayer.class);
		RedisCache cache = mock(RedisCache.class);
		AuctionDAO cached = new AuctionDAO();
		cached.setId("auction");
		cached.setEtag("stale");
		AuctionDAO fresh = new AuctionDAO();
		fresh.setId("auction");
		fresh.setEtag("fresh");
		when(mongo.readObj("auction", "auction", AuctionDAO.class)).thenReturn(fresh);

		Result<AuctionDAO> result = new DataLayer(mongo, cache).getAuctionForUpdate("auction");

		assertTrue(result.isOK());
		assertSame(fresh, result.value());
		assertEquals("fresh", result.value().getEtag());
		verify(mongo).readObj("auction", "auction", AuctionDAO.class);
		verify(cache).putObject(fresh);
	}
}
