package cc.utils;

/**
 * Names of the environment variables with the configuration. These are set as application
 * settings on the App Service and on the Functions app.
 */
public class AzureProperties {
	public static final String BLOB_KEY = "BlobStoreConnection";
	public static final String MONGODB_URI = "MONGODB_URI";
	public static final String MONGODB_DATABASE = "MONGODB_DATABASE";
	public static final String REDIS_HOST = "REDIS_HOST";
	public static final String REDIS_PORT = "REDIS_PORT";
	public static final String REDIS_TLS = "REDIS_TLS";
	public static final String REDIS_KEY = "REDIS_KEY";
	public static final String MAINTENANCE_KEY = "MAINTENANCE_KEY";
}
