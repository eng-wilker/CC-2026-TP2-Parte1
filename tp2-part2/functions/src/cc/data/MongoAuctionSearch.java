package cc.data;

import java.util.logging.Level;
import java.util.logging.Logger;

import com.mongodb.MongoException;

import cc.db.MongoDBLayer;
import cc.utils.Result;

public final class MongoAuctionSearch implements AuctionSearch {
	private static final Logger LOGGER = Logger.getLogger(MongoAuctionSearch.class.getName());
	private static volatile MongoAuctionSearch instance;
	private final MongoDBLayer database;

	public static MongoAuctionSearch getInstance() {
		if (instance == null) {
			synchronized (MongoAuctionSearch.class) {
				if (instance == null)
					instance = new MongoAuctionSearch(MongoDBLayer.getInstance());
			}
		}
		return instance;
	}

	MongoAuctionSearch(MongoDBLayer database) {
		this.database = database;
	}

	@Override
	public Result<String[]> search(String query, int offset, int limit) {
		try {
			return Result.ok(database.searchAuctionIds(query, offset, limit));
		} catch (MongoException e) {
			LOGGER.log(Level.WARNING, "MongoDB Search request failed", e);
			return Result.error(503);
		}
	}
}
