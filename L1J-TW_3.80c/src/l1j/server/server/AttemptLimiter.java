package l1j.server.server;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 限制密碼嘗試次數: 在時間內連續失敗達到上限後, 暫時不再受理
 */
public class AttemptLimiter {
	private static final int MAX_FAILURES = 5;

	private static final long WINDOW_MILLIS = 5 * 60 * 1000;

	/** 記錄超過此數量時, 清除過期的記錄 */
	private static final int CLEANUP_SIZE = 1000;

	private static final AttemptLimiter _instance = new AttemptLimiter();

	private static class Record {
		int failures;
		long lastFailure;
	}

	private final Map<String, Record> _records = new HashMap<String, Record>();

	public static AttemptLimiter getInstance() {
		return _instance;
	}

	/** 供測試覆寫 */
	protected long now() {
		return System.currentTimeMillis();
	}

	public synchronized boolean isBlocked(String key) {
		Record record = _records.get(key);
		if (record == null) {
			return false;
		}
		if (now() - record.lastFailure >= WINDOW_MILLIS) {
			_records.remove(key);
			return false;
		}
		return record.failures >= MAX_FAILURES;
	}

	public synchronized void fail(String key) {
		if (_records.size() >= CLEANUP_SIZE) {
			removeExpired();
		}
		Record record = _records.get(key);
		if ((record == null) || (now() - record.lastFailure >= WINDOW_MILLIS)) {
			record = new Record();
			_records.put(key, record);
		}
		record.failures++;
		record.lastFailure = now();
	}

	public synchronized void succeed(String key) {
		_records.remove(key);
	}

	private void removeExpired() {
		for (Iterator<Record> it = _records.values().iterator(); it.hasNext();) {
			if (now() - it.next().lastFailure >= WINDOW_MILLIS) {
				it.remove();
			}
		}
	}
}
