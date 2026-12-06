package cc.ops;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;

import cc.data.AuctionDAO;
import cc.data.DataLayer;
import cc.utils.Result;

class ExpiredAuctionMaintenanceTest {
	@Test
	void closesExpiredAuctionsAndSkipsOnesUpdatedConcurrently() {
		DataLayer database = mock(DataLayer.class);
		AuctionDAO expired = auction("expired");
		AuctionDAO changed = auction("changed");
		when(database.getExpiredAuctions()).thenReturn(Result.ok(new AuctionDAO[] { expired, changed }));
		when(database.closeExpiredAuction(expired)).thenReturn(Result.ok(true));
		when(database.closeExpiredAuction(changed)).thenReturn(Result.ok(false));

		Result<Integer> result = new AuctionOps(database).closeExpiredAuctions();

		assertTrue(result.isOK());
		assertEquals(1, result.value());
		verify(database).closeExpiredAuction(expired);
		verify(database).closeExpiredAuction(changed);
	}

	@Test
	void reportsDatabaseReadFailure() {
		DataLayer database = mock(DataLayer.class);
		when(database.getExpiredAuctions()).thenReturn(Result.error(503));

		assertEquals(503, new AuctionOps(database).closeExpiredAuctions().error());
		verify(database, never()).closeExpiredAuction(any());
	}

	private static AuctionDAO auction(String id) {
		AuctionDAO auction = new AuctionDAO();
		auction.setId(id);
		auction.setEtag("0");
		return auction;
	}
}
