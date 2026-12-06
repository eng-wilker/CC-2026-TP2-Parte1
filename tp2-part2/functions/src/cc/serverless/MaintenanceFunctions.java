package cc.serverless;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import com.microsoft.azure.functions.ExecutionContext;
import com.microsoft.azure.functions.HttpMethod;
import com.microsoft.azure.functions.HttpRequestMessage;
import com.microsoft.azure.functions.HttpResponseMessage;
import com.microsoft.azure.functions.HttpStatus;
import com.microsoft.azure.functions.annotation.AuthorizationLevel;
import com.microsoft.azure.functions.annotation.FunctionName;
import com.microsoft.azure.functions.annotation.HttpTrigger;

import cc.ops.AuctionOps;
import cc.utils.AzureProperties;
import cc.utils.Result;

public class MaintenanceFunctions {
	@FunctionName("auction-cache-refresh")
	public HttpResponseMessage refreshAuctionCaches(
			@HttpTrigger(name = "req", methods = { HttpMethod.POST },
					authLevel = AuthorizationLevel.ANONYMOUS, route = "maintenance/auction-cache-refresh")
			HttpRequestMessage<String> request,
			ExecutionContext context) {
		String configuredKey = System.getenv(AzureProperties.MAINTENANCE_KEY);
		if (configuredKey == null || configuredKey.isBlank()) {
			context.getLogger().severe("MAINTENANCE_KEY is not configured");
			return request.createResponseBuilder(HttpStatus.SERVICE_UNAVAILABLE).build();
		}
		if (!isAuthorized(configuredKey, Http.header(request, "X-Maintenance-Key")))
			return request.createResponseBuilder(HttpStatus.UNAUTHORIZED).build();

		Result<Void> result = AuctionOps.getInstance().refreshListingCaches();
		if (!result.isOK()) {
			context.getLogger().severe("Auction cache refresh failed with status " + result.error());
			return request.createResponseBuilder(status(result.error())).build();
		}
		context.getLogger().info("Auction cache refresh completed, invocation=" + context.getInvocationId());
		return request.createResponseBuilder(HttpStatus.OK).build();
	}

	@FunctionName("expired-auction-close")
	public HttpResponseMessage closeExpiredAuctions(
			@HttpTrigger(name = "req", methods = { HttpMethod.POST },
					authLevel = AuthorizationLevel.ANONYMOUS, route = "maintenance/expired-auction-close")
			HttpRequestMessage<String> request,
			ExecutionContext context) {
		String configuredKey = System.getenv(AzureProperties.MAINTENANCE_KEY);
		if (configuredKey == null || configuredKey.isBlank()) {
			context.getLogger().severe("MAINTENANCE_KEY is not configured");
			return request.createResponseBuilder(HttpStatus.SERVICE_UNAVAILABLE).build();
		}
		if (!isAuthorized(configuredKey, Http.header(request, "X-Maintenance-Key")))
			return request.createResponseBuilder(HttpStatus.UNAUTHORIZED).build();

		Result<Integer> result = AuctionOps.getInstance().closeExpiredAuctions();
		if (!result.isOK()) {
			context.getLogger().severe("Expired auction cleanup failed with status " + result.error());
			return request.createResponseBuilder(status(result.error())).build();
		}
		context.getLogger().info("Closed " + result.value() + " expired auctions, invocation="
				+ context.getInvocationId());
		return request.createResponseBuilder(HttpStatus.OK).body(result.value()).build();
	}

	static boolean isAuthorized(String configuredKey, String suppliedKey) {
		return configuredKey != null && !configuredKey.isBlank() && suppliedKey != null
				&& MessageDigest.isEqual(configuredKey.getBytes(StandardCharsets.UTF_8),
						suppliedKey.getBytes(StandardCharsets.UTF_8));
	}

	private static HttpStatus status(int code) {
		try {
			return HttpStatus.valueOf(code);
		} catch (IllegalArgumentException e) {
			return HttpStatus.INTERNAL_SERVER_ERROR;
		}
	}
}
