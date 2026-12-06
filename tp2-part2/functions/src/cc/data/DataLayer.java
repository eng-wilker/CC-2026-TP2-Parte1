package cc.data;

import java.lang.reflect.Array;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.mongodb.MongoException;
import com.mongodb.MongoSocketException;
import com.mongodb.MongoTimeoutException;
import com.mongodb.client.result.UpdateResult;

import cc.db.MongoDBLayer;
import cc.db.Filter;
import cc.utils.Result;

/**
 * Access to the stored data, used by cc.ops.
 */
public class DataLayer {
	private static final Logger LOGGER = Logger.getLogger(DataLayer.class.getName());
	private static DataLayer instance;

	public static synchronized DataLayer getInstance() {
		if (instance != null)
			return instance;
		instance = new DataLayer(MongoDBLayer.getInstance());
		return instance;
	}

	private final MongoDBLayer mongo;
	private final RedisCache cache;

	public DataLayer(MongoDBLayer mongo) {
		this(mongo, RedisCache.getInstance());
	}

	public DataLayer(MongoDBLayer mongo, RedisCache cache) {
		this.mongo = mongo;
		this.cache = cache;
	}

	public <T extends DBTypeDAO> Result<T> postObj(T obj) {
		try {
			T item = mongo.postObj(obj);
			cache.putObject(item);
			if (item instanceof AuctionDAO)
				cache.addRecentAuction((AuctionDAO) item);
			return Result.ok(item);
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	public <T extends DBTypeDAO> Result<T> updateObj(T obj) {
		try {
			UpdateResult result = mongo.updateObj(obj);
			if (result.getMatchedCount() == 0) {
				if (obj instanceof AuctionDAO && mongo.exists(obj.getId(), AuctionDAO.class))
					return Result.error(412);
				return Result.error(404);
			}
			if (obj instanceof AuctionDAO) {
				cache.updateRecentAuction((AuctionDAO) obj);
				cache.putObject(obj);
			} else {
				cache.putObject(obj);
			}
			return Result.ok(obj);
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	public Result<AuctionDAO> updateAuctionWinnerBid(AuctionDAO auction, BidDAO bid) {
		try {
			UpdateResult result = mongo.updateAuctionWinnerBid(auction, bid);
			if (result.getMatchedCount() == 0)
				return Result.error(412);
			cache.updateRecentAuction(auction);
			cache.putObject(auction);
			return Result.ok(auction);
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	public Result<AuctionDAO[]> getExpiredAuctions() {
		try {
			List<AuctionDAO> expired = mongo.getExpiredAuctions();
			return Result.ok(expired.toArray(AuctionDAO[]::new));
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	public Result<Boolean> closeExpiredAuction(AuctionDAO auction) {
		try {
			UpdateResult result = mongo.closeExpiredAuction(auction);
			if (result.getMatchedCount() == 0) {
				cache.deleteObject(auction.getId(), AuctionDAO.class);
				cache.invalidateAuctionListings();
				return Result.ok(false);
			}
			cache.updateRecentAuction(auction);
			cache.putObject(auction);
			cache.invalidateAuctionListings();
			return Result.ok(true);
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	public Result<AuctionDAO> getAuctionForUpdate(String id) {
		try {
			AuctionDAO auction = mongo.readObj(id, id, AuctionDAO.class);
			if (auction == null)
				return Result.error(404);
			cache.putObject(auction);
			return Result.ok(auction);
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	public <T extends DBTypeDAO> Result<T> getObj(String id, String partKey, Class<T> clazz) {
		try {
			T cached = cache.getObject(id, clazz);
			if (cached != null)
				return Result.ok(cached);
			T item = mongo.readObj(id, partKey, clazz);
			if (item == null)
				return Result.error(404);
			cache.putObject(item);
			return Result.ok(item);
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	public <T extends DBTypeDAO> Result<Void> delObj(String id, String partKey, Class<T> clazz) {
		try {
			if (!mongo.deleteObj(id, partKey, clazz))
				return Result.error(404);
			cache.deleteObject(id, clazz);
			if (clazz == AuctionDAO.class)
				cache.invalidateAuctionListings();
			return Result.ok();
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	public <T extends DBTypeDAO> Result<T> getObjById(String id, Class<T> clazz) {
		try {
			T cached = cache.getObject(id, clazz);
			if (cached != null)
				return Result.ok(cached);
			T item = mongo.getObjById(id, clazz);
			if (item == null)
				return Result.error(404);
			cache.putObject(item);
			return Result.ok(item);
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	public AuctionDAO[] getCachedAuctionList(String name) {
		return cache.getAuctionList(name);
	}

	public void putCachedAuctionList(String name, AuctionDAO[] auctions) {
		cache.putAuctionList(name, auctions);
	}

	public <T extends DBTypeDAO> Result<T[]> getObjs(int offset, int limit, Filter filter, Class<T> clazz) {
		return collect(() -> mongo.getObjs(offset, limit, filter, clazz), clazz);
	}

	public <T extends DBTypeDAO> Result<T[]> getInformationalObjs(int offset, int limit, Filter filter, Class<T> clazz) {
		return collect(() -> mongo.getObjs(offset, limit, filter, clazz), clazz);
	}

	/** Number of stored objects for each distinct value of a field, in a single query. */
	public <T extends DBTypeDAO> Result<Map<String, Integer>> countByField(String field, Class<T> clazz) {
		try {
			return Result.ok(mongo.countByField(field, clazz));
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	@SuppressWarnings("unchecked")
	private <T extends DBTypeDAO> Result<T[]> collect(java.util.function.Supplier<List<T>> q,
			Class<T> clazz) {
		try {
			List<T> result = q.get();
			for (T obj : result)
				cache.putObject(obj);
			return Result.ok(result.toArray((T[]) Array.newInstance(clazz, 0)));
		} catch (MongoException e) {
			return databaseError(e);
		}
	}

	private static <T> Result<T> databaseError(MongoException e) {
		LOGGER.log(Level.WARNING, "MongoDB operation failed", e);
		if (e.getCode() == 11000)
			return Result.error(409);
		if (e instanceof MongoTimeoutException || e instanceof MongoSocketException || e.getCode() == 50)
			return Result.error(503);
		return Result.error(500);
	}

	/** The session with this id, or 401. A String, not a Cookie: cc.ops has no web types. */
	public Result<Session> checkSession(String sessionId) {
		if (sessionId == null || sessionId.isEmpty())
			return Result.error(401);
		Result<SessionDAO> r = getObjById(sessionId, SessionDAO.class);
		// As in UserOps.auth: an unknown session is a 401, but a database error is not.
		if (!r.isOK())
			return Result.error(r.error() == 404 ? 401 : r.error());
		if (r.value().getUser() == null || r.value().getUser().isEmpty())
			return Result.error(401);
		return Result.ok(r.value().toSession());
	}

	/** As above, but the session must belong to userId. */
	public Result<Session> checkSession(String sessionId, String userId) {
		Result<Session> s = checkSession(sessionId);
		if (!s.isOK())
			return s;
		return s.value().getUser().equals(userId) ? s : Result.<Session>error(403);
	}
}
