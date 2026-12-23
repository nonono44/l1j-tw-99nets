package l1j.server.test;

import static org.junit.Assert.*;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

import l1j.server.server.Account;
import l1j.server.server.ClientThread;
import l1j.server.server.LoginController;
import l1j.server.server.Opcodes;
import l1j.server.server.PacketHandler;
import l1j.server.server.clientpackets.C_AuthLogin;
import l1j.server.server.model.L1World;
import l1j.server.server.model.Instance.L1PcInstance;

import org.junit.Before;
import org.junit.Test;

/** 連線、登入、密碼 */
public class ConnectionTest extends TestBase {
	private final LoginController _controller = LoginController.getInstance();

	@Before
	public void setUp() {
		_controller.setMaxAllowedOnlinePlayers(1000);
	}

	private static void login(Client client, String account, String password) throws Exception {
		new C_AuthLogin(packet(c(6), account, password), client);
	}

	@Test(timeout = 20000)
	public void 未登入的連線可以被踢除() throws Exception {
		ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
		Socket remote = new Socket("127.0.0.1", server.getLocalPort());
		Socket local = server.accept();
		ClientThread client = new ClientThread(local);
		Thread thread = new Thread(client);
		thread.setDaemon(true);
		thread.start();
		Thread.sleep(300);
		client.kick();
		assertTrue(local.isClosed());
		thread.join(5000);
		assertFalse("連線執行緒必須結束", thread.isAlive());
		remote.close();
		server.close();
	}

	@Test(timeout = 20000)
	public void 不接收資料的連線也可以被踢除() throws Exception {
		ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
		final Socket remote = new Socket("127.0.0.1", server.getLocalPort());
		final Socket local = server.accept();
		final ClientThread client = new ClientThread(local);
		Thread thread = new Thread(client);
		thread.setDaemon(true);
		thread.start();
		Thread.sleep(300);
		// 塞滿傳送緩衝區, 讓下一次送出卡住
		Thread filler = new Thread() {
			@Override
			public void run() {
				while (!local.isClosed()) {
					client.sendPacket(new l1j.server.server.serverpackets.S_SystemMessage(new String(new char[4000]).replace('\0', 'x')));
				}
			}
		};
		filler.setDaemon(true);
		filler.start();
		Thread.sleep(1500);
		Thread kicker = new Thread() {
			@Override
			public void run() {
				client.kick();
			}
		};
		kicker.setDaemon(true);
		kicker.start();
		kicker.join(8000);
		assertTrue(local.isClosed());
		remote.close();
		server.close();
	}

	@Test
	public void 登入前不處理遊戲封包() throws Exception {
		L1PcInstance victim = player();
		L1World.getInstance().removeObject(victim);
		Client client = new Client();
		new PacketHandler(client).handlePacket(packetOf(Opcodes.C_OPCODE_DELETECHAR, victim.getName()), null);
		assertTrue(client.sent.isEmpty());
		assertNull(queryString("SELECT DeleteTime FROM characters WHERE char_name='" + victim.getName() + "'"));
		new PacketHandler(client).handlePacket(packetOf(Opcodes.C_OPCODE_BEANFUNLOGINPACKET, c(6), unique("acc"), "pw"), null);
		assertNotNull("登入封包仍可使用", client.getAccount());
		_controller.logout(client);
	}

	@Test
	public void 一條連線只占一個名額() throws Exception {
		int before = _controller.getOnlinePlayerCount();
		Client client = new Client();
		String first = unique("slot");
		login(client, first, "pw");
		for (int i = 0; i < 5; i++) {
			login(client, unique("slot"), "pw");
		}
		assertEquals(before + 1, _controller.getOnlinePlayerCount());
		assertFalse("原本的帳號已登出", Account.load(first).isOnlined());
		_controller.logout(client);
		assertEquals(before, _controller.getOnlinePlayerCount());
	}

	@Test
	public void 遊戲中不可切換帳號() throws Exception {
		L1PcInstance pc = player();
		Account account = client(pc).getAccount();
		login(client(pc), unique("other"), "pw");
		assertSame(account, client(pc).getAccount());
	}

	@Test
	public void 舊連線登出不影響同帳號的新連線() throws Exception {
		String name = unique("dup");
		Client a = new Client();
		login(a, name, "pw");
		Account.online(a.getAccount(), false);
		Client b = new Client();
		login(b, name, "pw"); // 同帳號重複登入, 舊連線被移除
		Client c = new Client();
		login(c, name, "pw");
		int count = _controller.getOnlinePlayerCount();
		_controller.logout(a);
		assertEquals(count, _controller.getOnlinePlayerCount());
		_controller.logout(c);
	}

	@Test
	public void 密碼錯誤次數限制() throws Exception {
		String name = unique("brute");
		Account.create(name, "right", "", "");
		Client attacker = new Client("192.0.2.1");
		for (int i = 0; i < 5; i++) {
			login(attacker, name, "wrong" + i);
		}
		login(attacker, name, "right");
		assertNull("暫時不受理", attacker.getAccount());

		Client owner = new Client("192.0.2.2");
		login(owner, name, "right");
		assertNotNull("其他來源不受影響", owner.getAccount());
		_controller.logout(owner);
	}

	@Test
	public void 舊格式密碼可登入並自動轉換() throws Exception {
		String name = unique("legacy");
		Account.create(name, "x", "", "");
		// Base64(SHA1("secret"))
		execute("UPDATE accounts SET password='5en6G6MezRroT3XKqkdPOmY/BfQ=' WHERE login='" + name + "'");
		Account account = Account.load(name);
		assertFalse(account.validatePassword("wrong"));
		assertTrue(account.validatePassword("secret"));
		String stored = queryString("SELECT password FROM accounts WHERE login='" + name + "'");
		assertTrue(stored, stored.startsWith("P1$"));
		assertTrue("轉換後仍可登入", Account.load(name).validatePassword("secret"));
		assertFalse(Account.load(name).validatePassword("wrong"));
	}

	@Test
	public void 相同密碼的雜湊不同() throws Exception {
		String a = unique("salt");
		String b = unique("salt");
		Account.create(a, "same", "", "");
		Account.create(b, "same", "", "");
		String sql = "SELECT password FROM accounts WHERE login='";
		assertNotEquals(queryString(sql + a + "'"), queryString(sql + b + "'"));
		assertTrue("資料庫欄位沒有截斷", Account.load(a).validatePassword("same"));
	}
}
