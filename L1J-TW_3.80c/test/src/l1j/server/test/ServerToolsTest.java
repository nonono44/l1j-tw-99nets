package l1j.server.test;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.net.Socket;
import java.util.zip.GZIPInputStream;

import l1j.server.Config;
import l1j.server.server.AttemptLimiter;
import l1j.server.server.PasswordHash;
import l1j.server.server.storage.mysql.MysqlAutoBackup;
import l1j.server.telnet.TelnetServer;

import org.junit.After;
import org.junit.Test;

/** Telnet、自動備份、密碼工具(僅新版有的介面) */
public class ServerToolsTest extends TestBase {
	private static final File BACKUP_DIR = new File("DbBackup");

	@After
	public void restore() {
		Config.TELNET_BIND_ADDRESS = "127.0.0.1";
		Config.TELNET_PASSWORD = "";
		Config.CompressGzip = false;
		Config.DB_PASSWORD = "l1jtest";
	}

	private static int startTelnet(String address, String password) {
		Config.TELNET_SERVER_PORT = 0;
		Config.TELNET_BIND_ADDRESS = address;
		Config.TELNET_PASSWORD = password;
		return TelnetServer.getInstance().start();
	}

	/** 送出多行指令, 傳回第一行與所有內容 */
	private static String telnet(int port, String lines) throws Exception {
		Socket socket = new Socket("127.0.0.1", port);
		socket.setSoTimeout(5000);
		socket.getOutputStream().write(lines.getBytes("UTF-8"));
		socket.shutdownOutput();
		BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
		StringBuilder result = new StringBuilder();
		String line;
		while ((line = in.readLine()) != null) {
			result.append(line).append('\n');
		}
		socket.close();
		return result.toString();
	}

	@Test
	public void telnet_密碼() throws Exception {
		int port = startTelnet("127.0.0.1", "s3cret");
		assertFalse(telnet(port, "echo hello\n").contains("hello"));
		assertFalse(telnet(port, "auth wrong\necho hello\n").contains("hello"));
		assertTrue(telnet(port, "auth s3cret\necho hello\n").contains("hello"));
	}

	@Test
	public void telnet_本機可不設密碼_對外必須設定() throws Exception {
		int port = startTelnet("127.0.0.1", "");
		assertTrue(telnet(port, "echo hello\n").contains("hello"));
		assertEquals(-1, startTelnet("0.0.0.0", ""));
		assertNotEquals(-1, startTelnet("0.0.0.0", "s3cret"));
	}

	private static File[] backups() {
		File[] files = BACKUP_DIR.listFiles();
		return files == null ? new File[0] : files;
	}

	private static void clearBackups() {
		for (File f : backups()) {
			f.delete();
		}
	}

	@Test
	public void 備份_壓縮檔內容完整() throws Exception {
		clearBackups();
		Config.CompressGzip = true;
		new MysqlAutoBackup().run();
		assertEquals(1, backups().length);
		assertTrue(backups()[0].getName().endsWith(".sql.gz"));
		BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(new FileInputStream(backups()[0])), "UTF-8"));
		boolean table = false;
		boolean completed = false;
		String line;
		while ((line = in.readLine()) != null) {
			table |= line.contains("CREATE TABLE `accounts`");
			completed |= line.contains("Dump completed");
		}
		in.close();
		assertTrue(table && completed);
	}

	@Test
	public void 備份_失敗時不留下檔案() throws Exception {
		clearBackups();
		Config.DB_PASSWORD = "wrong";
		new MysqlAutoBackup().run();
		assertEquals(0, backups().length);
	}

	@Test
	public void 密碼雜湊_長度與驗證() throws Exception {
		String hash = PasswordHash.create("密碼");
		assertEquals("accounts.password 為 varchar(50)", 48, hash.length());
		assertTrue(PasswordHash.verify("密碼", hash));
		assertFalse(PasswordHash.verify("密碼 ", hash));
		assertFalse(PasswordHash.verify("x", ""));
		assertFalse(PasswordHash.verify(null, hash));
	}

	@Test
	public void 嘗試次數_時間到後解除() {
		final long[] now = { 0 };
		AttemptLimiter limiter = new AttemptLimiter() {
			@Override
			protected long now() {
				return now[0];
			}
		};
		for (int i = 0; i < 4; i++) {
			limiter.fail("k");
		}
		assertFalse(limiter.isBlocked("k"));
		limiter.fail("k");
		assertTrue(limiter.isBlocked("k"));
		assertFalse(limiter.isBlocked("other"));
		now[0] = 5 * 60 * 1000;
		assertFalse(limiter.isBlocked("k"));
		limiter.fail("k");
		limiter.succeed("k");
		assertFalse(limiter.isBlocked("k"));
	}
}
