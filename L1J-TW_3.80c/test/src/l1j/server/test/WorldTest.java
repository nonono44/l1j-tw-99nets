package l1j.server.test;

import static org.junit.Assert.*;

import java.io.File;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicInteger;

import l1j.server.server.clientpackets.*;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.datatables.MailTable;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1Inventory;
import l1j.server.server.model.L1Trade;
import l1j.server.server.model.Instance.L1BoardInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.serverpackets.S_Mail;

import org.junit.Test;

/** 信件、佈告欄、盟徽、移動、變身、道具並行處理 */
public class WorldTest extends TestBase {
	private static final int ITEM = 40141;
	private static final byte[] TEXT = { 'T', 0, 0, 0, 'S', 0, 'E', 0, 0, 0 };

	private static int mailTo(L1PcInstance receiver) throws Exception {
		return MailTable.getInstance().writeMail(0, receiver.getName(), player(), TEXT, receiver.getId());
	}

	@Test
	public void 信件_不可讀取刪除他人的信() throws Exception {
		L1PcInstance owner = player();
		L1PcInstance other = player();
		int id = mailTo(owner);
		new C_Mail(packet(c(0x10), id), client(other));
		new C_Mail(packet(c(0x30), id), client(other));
		new C_Mail(packet(c(0x60), 1, id), client(other));
		new C_Mail(packet(c(0x40), id), client(other));
		assertFalse(client(other).received(S_Mail.class));
		assertNotNull(MailTable.getMail(id));
		assertEquals(0, MailTable.getMail(id).getType());
		assertEquals("未讀", 0, MailTable.getMail(id).getReadStatus());
	}

	@Test
	public void 信件_自己的信正常使用() throws Exception {
		L1PcInstance owner = player();
		int id = mailTo(owner);
		new C_Mail(packet(c(0x10), id), client(owner));
		assertTrue(client(owner).received(S_Mail.class));
		assertEquals(1, MailTable.getMail(id).getReadStatus());
		new C_Mail(packet(c(0x40), id), client(owner));
		assertEquals(2, MailTable.getMail(id).getType());
		new C_Mail(packet(c(0x60), 1, id), client(owner));
		assertNull(MailTable.getMail(id));
	}

	@Test
	public void 信件_寄信收費與不完整內容() throws Exception {
		L1PcInstance sender = player(60);
		L1PcInstance receiver = player();
		new C_Mail(packet(c(0x20), h(0), receiver.getName(), new byte[] { 'T' }), client(sender));
		assertEquals(10, count(sender, ADENA));
		new C_Mail(packet(c(0x20), h(0), receiver.getName(), TEXT), client(sender));
		assertEquals("金幣不足時不寄出", 10, count(sender, ADENA));
	}

	@Test
	public void 佈告欄_金幣不足不可發文() throws Exception {
		L1PcInstance pc = player(299);
		L1NpcInstance board = place(pc, new L1BoardInstance(template(81126, "L1Board")));
		String count = "SELECT COUNT(*) FROM board WHERE name='" + pc.getName() + "'";
		new C_BoardWrite(packet(board.getId(), "t", "c"), client(pc));
		assertEquals("0", queryString(count));
		give(pc, ADENA, 1);
		new C_BoardWrite(packet(board.getId(), "t", "c"), client(pc));
		assertEquals("1", queryString(count));
		assertEquals(0, count(pc, ADENA));
	}

	@Test
	public void 盟徽_不完整與連續上傳() throws Exception {
		L1PcInstance leader = player();
		L1Clan clan = ClanTable.getInstance().getTemplate(clan(leader).getClanId());
		try {
			new C_EmblemUpload(packet(new byte[10]), client(leader));
		} catch (Exception e) {
			// 舊版會丟出例外
		}
		assertEquals(0, clan.getEmblemId());
		new C_EmblemUpload(packet(new byte[384]), client(leader));
		int emblemId = clan.getEmblemId();
		assertNotEquals(0, emblemId);
		assertEquals(384, new File("emblem/" + emblemId).length());
		new C_EmblemUpload(packet(new byte[384]), client(leader));
		assertEquals("60 秒內不可再次上傳", emblemId, clan.getEmblemId());
	}

	@Test
	public void 傳點_距離檢查() throws Exception {
		String[] v = queryString("SELECT CONCAT(src_x,',',src_y,',',new_x,',',new_y,',',new_mapid) FROM dungeon"
				+ " WHERE src_mapid=4 AND new_mapid=4 LIMIT 1").split(",");
		int x = Integer.parseInt(v[0]);
		int y = Integer.parseInt(v[1]);
		L1PcInstance pc = player();
		new C_EnterPortal(packet(h(x), h(y)), client(pc));
		assertEquals("距離太遠", 33430, pc.getX());
		pc.setX(x + 1);
		pc.setY(y);
		new C_EnterPortal(packet(h(x), h(y)), client(pc));
		assertEquals(Integer.parseInt(v[2]), pc.getX());
		assertEquals(Integer.parseInt(v[3]), pc.getY());
	}

	@Test
	public void 村莊傳送_只能在村莊內使用() throws Exception {
		L1PcInstance pc = player();
		pc.setX(33000); // 野外
		pc.setY(33000);
		assertFalse(pc.getMap().isSafetyZone(pc.getLocation()));
		new C_SendLocation(packet(c(0x30), h(1), h(1)), client(pc));
		assertEquals(33000, pc.getX());

		pc.setX(33975); // 亞丁村莊中心
		pc.setY(33250);
		assertTrue(pc.getMap().isSafetyZone(pc.getLocation()));
		new C_SendLocation(packet(c(0x30), h(9), h(9)), client(pc));
		assertEquals("不存在的地點", 33975, pc.getX());
		new C_SendLocation(packet(c(0x30), h(1), h(0)), client(pc));
		assertTrue("x=" + pc.getX(), pc.getX() >= 34079 && pc.getX() <= 34090);
	}

	@Test
	public void 移動_正常與不正常的方向() throws Exception {
		L1PcInstance pc = player();
		pc.startHpRegeneration();
		pc.startMpRegeneration();
		new C_MoveChar(packet(h(0), h(0), c(2 ^ 0x49)), client(pc));
		assertEquals(33431, pc.getX());
		try {
			new C_MoveChar(packet(h(0), h(0), c(200)), client(pc));
		} catch (ArrayIndexOutOfBoundsException e) {
			fail("不正常的方向必須忽略");
		}
		assertEquals(33431, pc.getX());
	}

	@Test
	public void 變身_不可替他人選擇() throws Exception {
		L1PcInstance victim = player();
		give(victim, 40088, 3);
		L1PcInstance attacker = player();
		new C_NPCAction(packet(victim.getId(), "none"), client(attacker));
		assertEquals(3, count(victim, 40088));
		victim.setShapeChange(true);
		new C_NPCAction(packet(victim.getId(), "none"), client(attacker));
		assertTrue(victim.isShapeChange());
		new C_NPCAction(packet(victim.getId(), "none"), client(victim));
		assertFalse("本人可以選擇", victim.isShapeChange());
	}

	// ---- 並行

	private interface Action {
		void run() throws Exception;
	}

	private static void race(final Action a, final Action b) throws Exception {
		final CyclicBarrier barrier = new CyclicBarrier(2);
		final Throwable[] error = new Throwable[1];
		Thread[] threads = new Thread[2];
		for (int i = 0; i < 2; i++) {
			final Action action = i == 0 ? a : b;
			threads[i] = new Thread() {
				@Override
				public void run() {
					try {
						barrier.await();
						action.run();
					} catch (Throwable t) {
						error[0] = t;
					}
				}
			};
			threads[i].start();
		}
		for (Thread t : threads) {
			t.join(20000);
			assertFalse("死結", t.isAlive());
		}
		if (error[0] != null) {
			throw new AssertionError(error[0]);
		}
	}

	@Test
	public void 並行_移除與轉移不可複製道具() throws Exception {
		for (int i = 0; i < 3000; i++) {
			final L1Inventory from = new L1Inventory();
			final L1Inventory to = new L1Inventory();
			final L1ItemInstance item = from.storeItem(ITEM, 100);
			final AtomicInteger removed = new AtomicInteger();
			race(new Action() {
				@Override
				public void run() {
					removed.set(from.removeItem(item, 100));
				}
			}, new Action() {
				@Override
				public void run() {
					from.tradeItem(item, 100, to);
				}
			});
			assertEquals("第 " + i + " 次", 100, removed.get() + to.countItems(ITEM) + from.countItems(ITEM));
		}
	}

	@Test
	public void 已取出的道具不可再次取出() throws Exception {
		// 背包內還有另一個相同的不可堆疊道具
		L1Inventory from = new L1Inventory();
		L1Inventory a = new L1Inventory();
		L1Inventory b = new L1Inventory();
		L1ItemInstance item = from.storeItem(1, 1);
		from.storeItem(1, 1);
		assertNotNull(from.tradeItem(item, 1, a));
		assertNull(from.tradeItem(item, 1, b));
		assertEquals(0, from.removeItem(item, 1));
		assertEquals(1, a.getSize());
		assertEquals(0, b.getSize());
		assertEquals(1, from.getSize());
	}

	@Test
	public void 並行_互相轉移不會死結() throws Exception {
		final L1Inventory a = new L1Inventory();
		final L1Inventory b = new L1Inventory();
		final L1ItemInstance x = a.storeItem(ITEM, 1000000);
		final L1ItemInstance y = b.storeItem(ITEM, 1000000);
		race(new Action() {
			@Override
			public void run() {
				for (int i = 0; i < 20000; i++) {
					a.tradeItem(x, 1, b);
				}
			}
		}, new Action() {
			@Override
			public void run() {
				for (int i = 0; i < 20000; i++) {
					b.tradeItem(y, 1, a);
				}
			}
		});
		assertEquals(2000000, a.countItems(ITEM) + b.countItems(ITEM));
	}

	@Test
	public void 並行_雙方同時確定交易() throws Exception {
		for (int i = 0; i < 100; i++) {
			final L1PcInstance a = player();
			final L1PcInstance b = player();
			L1ItemInstance item = give(a, ITEM, 10);
			give(b, ADENA, 500);
			a.setTradeID(b.getId());
			b.setTradeID(a.getId());
			new C_TradeAddItem(packet(item.getId(), 10), client(a));
			new C_TradeAddItem(packet(b.getInventory().findItemId(ADENA).getId(), 500), client(b));
			race(new Action() {
				@Override
				public void run() throws Exception {
					new C_TradeOK(packet(), client(a));
				}
			}, new Action() {
				@Override
				public void run() throws Exception {
					new C_TradeOK(packet(), client(b));
				}
			});
			assertEquals(10, count(b, ITEM));
			assertEquals(500, count(a, ADENA));
			assertEquals(0, a.getTradeID());
		}
	}

	@Test
	public void 交易_取消時歸還道具() throws Exception {
		L1PcInstance a = player();
		L1PcInstance b = player();
		L1ItemInstance item = give(a, ITEM, 10);
		a.setTradeID(b.getId());
		b.setTradeID(a.getId());
		new C_TradeAddItem(packet(item.getId(), 10), client(a));
		assertEquals(0, count(a, ITEM));
		new L1Trade().TradeCancel(b);
		assertEquals(10, count(a, ITEM));
	}
}
