package l1j.server.test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.LogManager;

import l1j.server.Config;
import l1j.server.L1DatabaseFactory;
import l1j.server.server.Account;
import l1j.server.server.ClientThread;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CharacterTable;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.datatables.NpcActionTable;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1World;
import l1j.server.server.model.gametime.L1GameTimeClock;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.serverpackets.ServerBasePacket;
import l1j.server.server.templates.L1Npc;

import org.junit.BeforeClass;

/**
 * 使用實際的封包類別、資料表與 MySQL 執行, 只有網路連線以 Client 代替。
 */
public abstract class TestBase {
	protected static final int ADENA = 40308;

	private static final AtomicInteger _seq = new AtomicInteger();

	private static boolean _initialized = false;

	@BeforeClass
	public static synchronized void setUpServer() throws Exception {
		if (_initialized) {
			return;
		}
		LogManager.getLogManager().reset();
		Config.load();
		Config.DB_URL = "jdbc:mysql://127.0.0.1:" + Integer.getInteger("test.db.port")
				+ "/l1jtw_test?useUnicode=true&characterEncoding=utf8";
		Config.DB_LOGIN = "l1jtest";
		Config.DB_PASSWORD = "l1jtest";
		L1DatabaseFactory.setDatabaseSettings(Config.DB_DRIVER, Config.DB_URL, Config.DB_LOGIN, Config.DB_PASSWORD);
		L1DatabaseFactory.getInstance();
		IdFactory.getInstance();
		L1World.getInstance();
		L1GameTimeClock.init();
		NpcActionTable.load();
		_initialized = true;
	}

	/** 記錄伺服器送出的封包 */
	protected static class Client extends ClientThread {
		final List<ServerBasePacket> sent = new ArrayList<ServerBasePacket>();
		private final String _ip;

		Client() {
			this("10.0.0." + _seq.incrementAndGet());
		}

		Client(String ip) {
			_ip = ip;
		}

		@Override
		public String getIp() {
			return _ip;
		}

		@Override
		public String getHostname() {
			return _ip;
		}

		@Override
		public synchronized void sendPacket(ServerBasePacket packet) {
			sent.add(packet);
		}

		boolean received(Class<?> type) {
			for (ServerBasePacket p : sent) {
				if (type.isInstance(p)) {
					return true;
				}
			}
			return false;
		}
	}

	/** 組成客戶端封包: Integer=readD, Short=readH, Byte=readC, String=readS, byte[]=原始資料 */
	protected static byte[] packet(Object... values) throws Exception {
		return packetOf(0, values);
	}

	protected static byte[] packetOf(int opcode, Object... values) throws Exception {
		ByteBuffer b = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
		b.put((byte) opcode);
		for (Object v : values) {
			if (v instanceof Integer) {
				b.putInt((Integer) v);
			} else if (v instanceof Short) {
				b.putShort((Short) v);
			} else if (v instanceof Byte) {
				b.put((Byte) v);
			} else if (v instanceof byte[]) {
				b.put((byte[]) v);
			} else {
				b.put(((String) v).getBytes(Config.CLIENT_LANGUAGE_CODE)).put((byte) 0);
			}
		}
		return Arrays.copyOf(b.array(), b.position());
	}

	protected static byte c(int i) {
		return (byte) i;
	}

	protected static short h(int i) {
		return (short) i;
	}

	protected static String unique(String prefix) {
		return prefix + _seq.incrementAndGet();
	}

	protected static Client client(L1PcInstance pc) {
		return (Client) pc.getNetConnection();
	}

	/** 建立已登入、已進入遊戲的王族 */
	protected static L1PcInstance player() throws Exception {
		return player(0);
	}

	protected static L1PcInstance player(int adena) throws Exception {
		String name = unique("t");
		Account account = Account.create("acc" + name, "pw", "10.0.0.1", "test");
		L1PcInstance pc = new L1PcInstance();
		pc.setId(IdFactory.getInstance().nextId());
		pc.setName(name);
		pc.setAccountName(account.getName());
		pc.setType(0);
		pc.setClassId(0);
		pc.addBaseStr((byte) 20);
		pc.addBaseDex((byte) 10);
		pc.addBaseCon((byte) 11);
		pc.addBaseWis((byte) 11);
		pc.addBaseCha((byte) 13);
		pc.addBaseInt((byte) 10);
		pc.addBaseMaxHp((short) 100);
		pc.addBaseMaxMp((short) 100);
		pc.setCurrentHp(100);
		pc.setExp(l1j.server.server.datatables.ExpTable.getExpByLevel(20));
		pc.setLevel(20);
		pc.setTitle("");
		pc.setClanname("");
		pc.setBirthday();
		pc.setX(33430);
		pc.setY(32810);
		pc.setMap((short) 4);
		CharacterTable.getInstance().storeNewCharacter(pc);
		Client client = new Client();
		client.setAccount(Account.load(account.getName()));
		client.setActiveChar(pc);
		pc.setNetConnection(client);
		pc.setPacketOutput(client);
		L1World.getInstance().storeObject(pc);
		if (adena > 0) {
			pc.getInventory().storeItem(ADENA, adena);
		}
		return pc;
	}

	protected static int count(L1PcInstance pc, int itemId) {
		return pc.getInventory().countItems(itemId);
	}

	protected static L1ItemInstance give(L1PcInstance pc, int itemId, int count) {
		return pc.getInventory().storeItem(itemId, count);
	}

	/** 在玩家旁邊放置 NPC */
	protected static L1NpcInstance npc(L1PcInstance near, int npcId, String impl) {
		return place(near, new L1NpcInstance(template(npcId, impl)));
	}

	protected static L1Npc template(int npcId, String impl) {
		L1Npc npc = new L1Npc();
		npc.set_npcId(npcId);
		npc.setImpl(impl);
		npc.set_name("npc");
		return npc;
	}

	protected static L1NpcInstance place(L1PcInstance near, L1NpcInstance npc) {
		npc.setId(IdFactory.getInstance().nextId());
		npc.setX(near.getX());
		npc.setY(near.getY());
		npc.setMap(near.getMapId());
		L1World.getInstance().storeObject(npc);
		return npc;
	}

	/** 建立血盟, leader 成為君主 */
	protected static L1Clan clan(L1PcInstance leader) throws Exception {
		L1Clan clan = ClanTable.getInstance().createClan(leader, unique("clan"));
		join(leader, clan, L1Clan.CLAN_RANK_PRINCE);
		return clan;
	}

	protected static void join(L1PcInstance pc, L1Clan clan, int rank) {
		pc.setClanid(clan.getClanId());
		pc.setClanname(clan.getClanName());
		pc.setClanRank(rank);
	}

	protected static String queryString(String sql) throws Exception {
		Connection con = L1DatabaseFactory.getInstance().getConnection();
		try {
			Statement st = con.createStatement();
			ResultSet rs = st.executeQuery(sql);
			String result = rs.next() ? rs.getString(1) : null;
			rs.close();
			st.close();
			return result;
		} finally {
			con.close();
		}
	}

	protected static void execute(String sql) throws Exception {
		Connection con = L1DatabaseFactory.getInstance().getConnection();
		try {
			Statement st = con.createStatement();
			st.execute(sql);
			st.close();
		} finally {
			con.close();
		}
	}
}
