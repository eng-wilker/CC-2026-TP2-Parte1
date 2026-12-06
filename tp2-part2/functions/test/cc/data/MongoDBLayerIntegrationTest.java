package cc.data;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Date;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.bson.Document;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.result.UpdateResult;

import cc.db.MongoDBLayer;

@EnabledIfEnvironmentVariable(named = "MONGODB_INTEGRATION_TESTS", matches = "true")
class MongoDBLayerIntegrationTest {
	private MongoClient client;
	private MongoDBLayer database;
	private DataLayer data;
	private AuctionDAO auction;
	private AuctionDAO noEndTime;

	@BeforeEach
	void connect() {
		String uri = System.getenv("MONGODB_URI");
		String dbName = System.getenv().getOrDefault("MONGODB_DATABASE", "cc-tp2-test");
		client = MongoClients.create(MongoClientSettings.builder().applyConnectionString(
				new com.mongodb.ConnectionString(uri)).build());
		database = new MongoDBLayer(client, dbName);
		data = new DataLayer(database, new RedisCache(null));
		auction = new AuctionDAO();
		auction.setId(UUID.randomUUID().toString());
		auction.setStatus(AuctionDAO.OPEN);
		auction.setMinimumPrice(5);
		auction.setEndTime(new Date(System.currentTimeMillis() + 60_000));
		database.postObj(auction);
	}

	@AfterEach
	void close() {
		if (database != null && auction != null)
			database.deleteObj(auction.getId(), auction.getId(), AuctionDAO.class);
		if (database != null && noEndTime != null)
			database.deleteObj(noEndTime.getId(), noEndTime.getId(), AuctionDAO.class);
		if (client != null)
			client.close();
	}

	@Test
	void atomicallyAcceptsOnlyAStillValidHigherBid() {
		assertEquals(404, data.getObjById("missing-" + UUID.randomUUID(), AuctionDAO.class).error());
		assertEquals(409, data.postObj(auction).error());

		String originalEtag = auction.getEtag();
		assertEquals(0, database.updateAuctionWinnerBid(auction, bid(4)).getMatchedCount());
		assertEquals(originalEtag, auction.getEtag());
		assertNull(auction.getWinnerBid());

		BidDAO first = bid(10);
		UpdateResult accepted = database.updateAuctionWinnerBid(auction, first);
		Document storedAuction = client.getDatabase(System.getenv().getOrDefault("MONGODB_DATABASE", "cc-tp2-test"))
				.getCollection("auctions").find(new Document("_id", auction.getId())).first();
		assertEquals(1, accepted.getMatchedCount(), storedAuction == null ? "auction missing" : storedAuction.toJson());

		AuctionDAO persisted = database.getObjById(auction.getId(), AuctionDAO.class);
		assertEquals(10, persisted.getWinnerBid().getValue());
		assertEquals("1", persisted.getEtag());
		assertEquals(persisted.getEtag(), auction.getEtag());

		UpdateResult equalBid = database.updateAuctionWinnerBid(persisted, bid(10));
		assertEquals(0, equalBid.getMatchedCount());
		assertEquals("1", persisted.getEtag());
		assertEquals(10, persisted.getWinnerBid().getValue());

		persisted.setEndTime(new Date(System.currentTimeMillis() - 1_000));
		database.updateObj(persisted);
		AuctionDAO expired = database.getObjById(auction.getId(), AuctionDAO.class);
		assertEquals(0, database.updateAuctionWinnerBid(expired, bid(11)).getMatchedCount());

		noEndTime = new AuctionDAO();
		noEndTime.setId(UUID.randomUUID().toString());
		noEndTime.setStatus(AuctionDAO.OPEN);
		database.postObj(noEndTime);
		assertEquals(1, database.getExpiredAuctions().size());

		UpdateResult closed = database.closeExpiredAuction(expired);
		assertEquals(1, closed.getMatchedCount());
		assertEquals(AuctionDAO.CLOSED, expired.getStatus());
		assertEquals(0, database.getExpiredAuctions().size());
	}

	private BidDAO bid(float value) {
		return new BidDAO(new Bid(UUID.randomUUID().toString(), auction.getId(), "bidder", value, new Date()));
	}
}
