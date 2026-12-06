package cc.db;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.descending;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.bson.Document;
import org.bson.BsonType;
import org.bson.conversions.Bson;
import org.bson.codecs.configuration.CodecRegistry;

import com.mongodb.MongoClientSettings;
import com.mongodb.client.AggregateIterable;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import com.mongodb.client.result.UpdateResult;
import com.mongodb.ConnectionString;
import org.bson.codecs.pojo.PojoCodecProvider;

import cc.data.AuctionDAO;
import cc.data.Bid;
import cc.data.BidDAO;
import cc.data.DBTypeDAO;
import cc.data.MediaDAO;
import cc.data.QuestionDAO;
import cc.data.SessionDAO;
import cc.data.UserDAO;
import cc.utils.AzureProperties;

import static org.bson.codecs.configuration.CodecRegistries.fromProviders;
import static org.bson.codecs.configuration.CodecRegistries.fromRegistries;

public final class MongoDBLayer {
	public static final String AUCTION_SEARCH_INDEX = "lab5-auctions";
	private static final String DEFAULT_DATABASE = "cc-tp2";
	private static final String[] AUCTION_SEARCH_FIELDS = { "title", "description" };
	private static final Map<Class<?>, String> COLLECTIONS = Map.of(
			UserDAO.class, "users",
			MediaDAO.class, "media",
			AuctionDAO.class, "auctions",
			BidDAO.class, "bids",
			QuestionDAO.class, "questions",
			SessionDAO.class, "sessions");
	private static MongoDBLayer instance;

	public static synchronized MongoDBLayer getInstance() {
		if (instance == null) {
			String uri = requiredSetting(AzureProperties.MONGODB_URI);
			String database = System.getenv(AzureProperties.MONGODB_DATABASE);
			if (database == null || database.isBlank())
				database = DEFAULT_DATABASE;
			MongoClientSettings settings = MongoClientSettings.builder()
					.applyConnectionString(new ConnectionString(uri))
					.applyToClusterSettings(builder -> builder.serverSelectionTimeout(1, TimeUnit.SECONDS))
					.applyToSocketSettings(builder -> builder
							.connectTimeout(1, TimeUnit.SECONDS)
							.readTimeout(3, TimeUnit.SECONDS))
					.build();
			instance = new MongoDBLayer(MongoClients.create(settings), database);
		}
		return instance;
	}

	private static String requiredSetting(String name) {
		String value = System.getenv(name);
		if (value == null || value.isBlank())
			throw new IllegalStateException(name + " is not configured");
		return value;
	}

	private final MongoClient client;
	private final MongoDatabase database;

	public MongoDBLayer(MongoClient client, String databaseName) {
		this.client = client;
		CodecRegistry codecRegistry = fromRegistries(
				MongoClientSettings.getDefaultCodecRegistry(),
				fromProviders(PojoCodecProvider.builder().automatic(true).build()));
		this.database = client.getDatabase(databaseName).withCodecRegistry(codecRegistry);
	}

	public <T extends DBTypeDAO> T postObj(T obj) {
		if (obj.getId() == null)
			obj.setId(java.util.UUID.randomUUID().toString());
		if (obj instanceof AuctionDAO)
			((AuctionDAO) obj).setEtag("0");
		obj.set_ts(Long.toString(System.currentTimeMillis()));
		collection(typeOf(obj)).insertOne(obj);
		return obj;
	}

	public <T extends DBTypeDAO> UpdateResult updateObj(T obj) {
		Bson filter = eq("_id", obj.getId());
		if (obj instanceof AuctionDAO) {
			AuctionDAO auction = (AuctionDAO) obj;
			String expectedEtag = auction.getEtag();
			filter = and(filter, eq("etag", expectedEtag));
			auction.setEtag(nextEtag(expectedEtag));
		}
		obj.set_ts(Long.toString(System.currentTimeMillis()));
		return collection(typeOf(obj)).replaceOne(filter, obj);
	}

	public UpdateResult updateAuctionWinnerBid(AuctionDAO auction, BidDAO bid) {
		String expectedEtag = auction.getEtag();
		String nextEtag = nextEtag(expectedEtag);
		Bson filter = and(
				eq("_id", auction.getId()),
				eq("etag", expectedEtag),
				eq("status", AuctionDAO.OPEN),
				lte("minimumPrice", bid.getValue()),
				endTimeIsValid(),
				winnerIsLower(bid.getValue()));
		String updatedAt = Long.toString(System.currentTimeMillis());
		UpdateResult result = collection(AuctionDAO.class).updateOne(filter,
				Updates.combine(
						Updates.set("winnerBid", bid.toBid()),
						Updates.set("etag", nextEtag),
						Updates.set("_ts", updatedAt)));
		if (result.getMatchedCount() == 1) {
			auction.setWinnerBid(bid.toBid());
			auction.setEtag(nextEtag);
			auction.set_ts(updatedAt);
		}
		return result;
	}

	public List<AuctionDAO> getExpiredAuctions() {
		return collection(AuctionDAO.class).find(expiredAuctionPredicate()).into(new ArrayList<>());
	}

	public UpdateResult closeExpiredAuction(AuctionDAO auction) {
		String expectedEtag = auction.getEtag();
		String nextEtag = nextEtag(expectedEtag);
		Bson filter = and(
				eq("_id", auction.getId()),
				eq("etag", expectedEtag),
				expiredAuctionPredicate());
		String updatedAt = Long.toString(System.currentTimeMillis());
		UpdateResult result = collection(AuctionDAO.class).updateOne(filter,
				Updates.combine(
						Updates.set("status", AuctionDAO.CLOSED),
						Updates.set("etag", nextEtag),
						Updates.set("_ts", updatedAt)));
		if (result.getMatchedCount() == 1) {
			auction.setStatus(AuctionDAO.CLOSED);
			auction.setEtag(nextEtag);
			auction.set_ts(updatedAt);
		}
		return result;
	}

	private static Bson expiredAuctionPredicate() {
		return and(
				eq("status", AuctionDAO.OPEN),
				type("endTime", BsonType.DATE_TIME),
				Filters.expr(new Document("$lte", Arrays.asList("$endTime", "$$NOW"))));
	}

	private static Bson endTimeIsValid() {
		return Filters.expr(new Document("$or", Arrays.asList(
				new Document("$eq", Arrays.asList(new Document("$ifNull", Arrays.asList("$endTime", null)), null)),
				new Document("$gt", Arrays.asList("$endTime", "$$NOW")))));
	}

	private static Bson winnerIsLower(float value) {
		return or(
				Filters.exists("winnerBid.value", false),
				eq("winnerBid.value", null),
				lt("winnerBid.value", value));
	}

	private static String nextEtag(String etag) {
		if (etag == null)
			throw new IllegalStateException("Auction update requires an ETag");
		try {
			return Long.toString(Math.addExact(Long.parseLong(etag), 1));
		} catch (NumberFormatException | ArithmeticException e) {
			throw new IllegalStateException("Auction ETag is not a valid version", e);
		}
	}

	public <T extends DBTypeDAO> T readObj(String id, String partKey, Class<T> clazz) {
		Bson filter = eq("_id", id);
		if (clazz == BidDAO.class || clazz == QuestionDAO.class)
			filter = and(filter, eq("auctionId", partKey));
		return collection(clazz).find(filter).first();
	}

	public <T extends DBTypeDAO> T getObjById(String id, Class<T> clazz) {
		return collection(clazz).find(eq("_id", id)).first();
	}

	public <T extends DBTypeDAO> boolean deleteObj(String id, String partKey, Class<T> clazz) {
		Bson filter = eq("_id", id);
		if (clazz == BidDAO.class || clazz == QuestionDAO.class)
			filter = and(filter, eq("auctionId", partKey));
		return collection(clazz).deleteOne(filter).getDeletedCount() == 1;
	}

	public <T extends DBTypeDAO> List<T> getObjs(int offset, int limit, Filter filter, Class<T> clazz) {
		Bson mongoFilter = filter == null ? new Document() : toBson(filter);
		com.mongodb.client.FindIterable<T> query = collection(clazz).find(mongoFilter).sort(descending("_ts"));
		if (offset >= 0 && limit > 0)
			query = query.skip(offset).limit(limit);
		return query.into(new ArrayList<>());
	}

	public <T extends DBTypeDAO> Map<String, Integer> countByField(String field, Class<T> clazz) {
		validateField(field);
		List<Bson> pipeline = List.of(
				new Document("$match", new Document(field, new Document("$ne", null))),
				new Document("$group", new Document("_id", "$" + field)
						.append("count", new Document("$sum", 1))));
		Map<String, Integer> counts = new HashMap<>();
		for (Document row : collection(clazz).aggregate(pipeline, Document.class)) {
			Object value = row.get("_id");
			if (value != null)
				counts.put(value.toString(), row.getInteger("count"));
		}
		return counts;
	}

	public String[] searchAuctionIds(String query, int offset, int limit) {
		Document textSearch = new Document("query", query)
				.append("path", Arrays.asList(AUCTION_SEARCH_FIELDS))
				.append("matchCriteria", "all");
		List<Bson> pipeline = new ArrayList<>();
		pipeline.add(new Document("$search", new Document("index", AUCTION_SEARCH_INDEX).append("text", textSearch)));
		if (offset > 0)
			pipeline.add(new Document("$skip", offset));
		pipeline.add(new Document("$limit", limit));
		pipeline.add(new Document("$project", new Document("id", "$_id").append("_id", 0)));

		AggregateIterable<Document> results = database.getCollection("auctions")
				.aggregate(pipeline)
				.maxTime(2, TimeUnit.SECONDS);
		List<String> ids = new ArrayList<>();
		for (Document result : results) {
			Object id = result.get("id");
			if (!(id instanceof String))
				throw new IllegalStateException("MongoDB Search returned a document without a string id");
			ids.add((String) id);
		}
		return ids.toArray(String[]::new);
	}

	public boolean exists(String id, Class<? extends DBTypeDAO> clazz) {
		return database.getCollection(collectionName(clazz)).find(eq("_id", id)).projection(new Document("_id", 1))
				.first() != null;
	}

	public void close() {
		client.close();
	}

	private Bson toBson(Filter filter) {
		validateField(filter.getField());
		switch (filter.getOperator()) {
			case "=":
				return eq(filter.getField(), filter.getValue());
			case "!=":
				return ne(filter.getField(), filter.getValue());
			case ">":
				return gt(filter.getField(), filter.getValue());
			case ">=":
				return gte(filter.getField(), filter.getValue());
			case "<":
				return lt(filter.getField(), filter.getValue());
			case "<=":
				return lte(filter.getField(), filter.getValue());
			default:
				throw new IllegalArgumentException("Unsupported filter operator");
		}
	}

	private static void validateField(String field) {
		if (field == null || !field.matches("[A-Za-z][A-Za-z0-9_]*"))
			throw new IllegalArgumentException("Invalid MongoDB field name");
	}

	private static String collectionName(Class<?> clazz) {
		String name = COLLECTIONS.get(clazz);
		if (name == null)
			throw new IllegalArgumentException("Unknown class type: " + clazz.getName());
		return name;
	}

	private <T extends DBTypeDAO> MongoCollection<T> collection(Class<T> clazz) {
		return database.getCollection(collectionName(clazz), clazz);
	}

	@SuppressWarnings("unchecked")
	private static <T extends DBTypeDAO> Class<T> typeOf(T obj) {
		return (Class<T>) obj.getClass();
	}
}
