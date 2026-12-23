package l1j.server.test;

import static org.junit.Assert.*;

import java.util.List;

import l1j.server.server.clientpackets.C_Amount;
import l1j.server.server.clientpackets.C_NPCAction;
import l1j.server.server.clientpackets.C_Result;
import l1j.server.server.clientpackets.C_Shop;
import l1j.server.server.datatables.ShopTable;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.templates.L1PrivateShopBuyList;
import l1j.server.server.templates.L1PrivateShopSellList;
import l1j.server.server.templates.L1ShopItem;

import org.junit.Test;

/** NPC 商店、NPC 製作、旅館、個人商店 */
public class ShopTest extends TestBase {
	private static final int SHOP_NPC = 70001;
	private static final int LEATHER = 40405;
	private static final int HARD_LEATHER = 40406;
	private static final int INN_KEY = 40312;

	private static List<L1ShopItem> goods() {
		return ShopTable.getInstance().get(SHOP_NPC).getSellingItems();
	}

	private static int good(int order) {
		return goods().get(order).getItemId();
	}

	private static void buy(L1PcInstance pc, int... orderAndCount) throws Exception {
		L1NpcInstance npc = npc(pc, SHOP_NPC, "L1Merchant");
		Object[] values = new Object[3 + orderAndCount.length];
		values[0] = npc.getId();
		values[1] = c(0);
		values[2] = h(orderAndCount.length / 2);
		for (int i = 0; i < orderAndCount.length; i++) {
			values[3 + i] = orderAndCount[i];
		}
		new C_Result(packet(values), client(pc));
	}

	@Test
	public void 商店_正常購買() throws Exception {
		L1PcInstance pc = player(100000);
		buy(pc, 0, 3, 1, 2);
		assertEquals(3, count(pc, good(0)));
		assertEquals(2, count(pc, good(1)));
		int paid = 100000 - count(pc, ADENA);
		int price = goods().get(0).getPrice() * 3 + goods().get(1).getPrice() * 2;
		assertTrue("paid=" + paid, paid >= price && paid <= price * 2);
	}

	@Test
	public void 商店_負數數量整筆不成立() throws Exception {
		L1PcInstance pc = player(1000);
		buy(pc, 0, 100, 1, -99);
		assertEquals(1000, count(pc, ADENA));
		assertEquals(0, count(pc, good(0)));
	}

	@Test
	public void 商店_總額溢位不成立() throws Exception {
		// 稅後單價 201, 兩筆合計剛好超過 2^32
		L1PcInstance pc = player(1000);
		buy(pc, 0, 10683998, 0, 10683999);
		assertEquals(1000, count(pc, ADENA));
		assertEquals(0, count(pc, good(0)));
	}

	@Test
	public void 商店_不存在的編號不會出錯() throws Exception {
		L1PcInstance pc = player(1000);
		buy(pc, goods().size(), 1);
		buy(pc, -1, 1);
		assertEquals(1000, count(pc, ADENA));
	}

	private static int[] sellable() throws Exception {
		String row = queryString("SELECT CONCAT(s.npc_id,',',s.item_id) FROM shop s JOIN etcitem e USING(item_id)"
				+ " WHERE s.purchasing_price>100 AND e.stackable=1 AND e.weight<100 ORDER BY s.npc_id,s.item_id LIMIT 1");
		String[] v = row.split(",");
		return new int[] { Integer.parseInt(v[0]), Integer.parseInt(v[1]) };
	}

	private static void sell(L1PcInstance pc, int npcId, int objectId, int count) throws Exception {
		L1NpcInstance npc = npc(pc, npcId, "L1Merchant");
		new C_Result(packet(npc.getId(), c(1), h(1), objectId, count), client(pc));
	}

	@Test
	public void 商店_正常賣出與金幣上限() throws Exception {
		int[] s = sellable();
		L1PcInstance pc = player(1000);
		L1ItemInstance item = give(pc, s[1], 5);
		sell(pc, s[0], item.getId(), 2);
		assertEquals(3, count(pc, s[1]));
		assertTrue(count(pc, ADENA) >= 1200);

		L1PcInstance rich = player(1999999999);
		item = give(rich, s[1], 5);
		sell(rich, s[0], item.getId(), 2);
		assertEquals("金幣會超過上限時不收走道具", 5, count(rich, s[1]));
		assertEquals(1999999999, count(rich, ADENA));
	}

	private static void craft(L1PcInstance pc, int amount) throws Exception {
		L1NpcInstance npc = npc(pc, 70904, "L1Merchant");
		new C_Amount(packet(npc.getId(), amount, c(0), "request hard leather"), client(pc));
	}

	@Test
	public void 製作_正常與材料不足() throws Exception {
		L1PcInstance pc = player();
		give(pc, LEATHER, 50);
		craft(pc, 2);
		assertEquals(10, count(pc, LEATHER));
		assertEquals(2, count(pc, HARD_LEATHER));
		craft(pc, 1);
		assertEquals(10, count(pc, LEATHER));
		assertEquals(2, count(pc, HARD_LEATHER));
	}

	@Test
	public void 製作_數量溢位不可免費取得() throws Exception {
		for (int amount : new int[] { 1 << 30, 1 << 29, 214748365, Integer.MAX_VALUE, -1, 0 }) {
			L1PcInstance pc = player();
			craft(pc, amount);
			assertEquals("amount=" + amount, 0, count(pc, HARD_LEATHER));
		}
	}

	@Test
	public void 旅館_正常租用與退租() throws Exception {
		execute("UPDATE inn SET lodger_id=0, due_time='2010-01-01' WHERE npcid=70012");
		L1PcInstance pc = player(1000);
		pc.setInnRoomNumber(1);
		L1NpcInstance npc = npc(pc, 70012, "L1Merchant");
		new C_Amount(packet(npc.getId(), 2, c(0), "inn2"), client(pc));
		assertEquals(400, count(pc, ADENA));
		assertEquals(2, count(pc, INN_KEY));
		new C_NPCAction(packet(npc.getId(), "return"), client(pc));
		assertEquals("退 60 + 20 * 2", 500, count(pc, ADENA));
		assertEquals(0, count(pc, INN_KEY));
	}

	@Test
	public void 旅館_鑰匙數量溢位() throws Exception {
		for (int amount : new int[] { 8589936, 1 << 30, 9, -1 }) {
			L1PcInstance pc = player(100000);
			pc.setInnRoomNumber(2);
			L1NpcInstance npc = npc(pc, 70012, "L1Merchant");
			new C_Amount(packet(npc.getId(), amount, c(0), "inn2"), client(pc));
			assertEquals("amount=" + amount, 0, count(pc, INN_KEY));
			assertEquals(100000, count(pc, ADENA));
		}
	}

	// ---- 個人商店

	private static L1ItemInstance listForSale(L1PcInstance owner, int itemId, int count, int price) {
		L1ItemInstance item = give(owner, itemId, count);
		L1PrivateShopSellList entry = new L1PrivateShopSellList();
		entry.setItemObjectId(item.getId());
		entry.setSellPrice(price);
		entry.setSellTotalCount(count);
		owner.getSellList().add(entry);
		owner.setPrivateShop(true);
		return item;
	}

	private static void listToBuy(L1PcInstance owner, int itemId, int count, int price) {
		L1ItemInstance sample = give(owner, itemId, 1);
		L1PrivateShopBuyList entry = new L1PrivateShopBuyList();
		entry.setItemObjectId(sample.getId());
		entry.setBuyPrice(price);
		entry.setBuyTotalCount(count);
		owner.getBuyList().add(entry);
		owner.setPrivateShop(true);
	}

	private static void buyFrom(L1PcInstance buyer, L1PcInstance owner, int order, int count) throws Exception {
		buyer.setPartnersPrivateShopItemCount(owner.getSellList().size());
		new C_Result(packet(owner.getId(), c(0), h(1), order, count), client(buyer));
	}

	private static void sellTo(L1PcInstance seller, L1PcInstance owner, L1ItemInstance item, int count, int order) throws Exception {
		new C_Result(packet(owner.getId(), c(1), h(1), item.getId(), c(count), c(count >> 8), c(count >> 16), c(order)), client(seller));
	}

	@Test
	public void 個人商店_正常購買到賣完() throws Exception {
		L1PcInstance owner = player();
		L1PcInstance buyer = player(1000);
		listForSale(owner, good(0), 3, 100);
		buyFrom(buyer, owner, 0, 2);
		assertEquals(800, count(buyer, ADENA));
		assertEquals(200, count(owner, ADENA));
		assertEquals(2, count(buyer, good(0)));
		buyFrom(buyer, owner, 0, 99);
		assertEquals(3, count(buyer, good(0)));
		assertEquals(700, count(buyer, ADENA));
		assertTrue("賣完後從清單移除", owner.getSellList().isEmpty());
		assertFalse(owner.isTradingInPrivateShop());
	}

	@Test
	public void 個人商店_金幣不足() throws Exception {
		L1PcInstance owner = player();
		L1PcInstance buyer = player(50);
		listForSale(owner, good(0), 1, 100);
		buyFrom(buyer, owner, 0, 1);
		assertEquals(50, count(buyer, ADENA));
		assertEquals(1, count(owner, good(0)));
	}

	@Test
	public void 個人商店_購買總價溢位() throws Exception {
		L1PcInstance owner = player();
		L1PcInstance buyer = player(1000);
		listForSale(owner, good(0), 3, 1431655766);
		buyFrom(buyer, owner, 0, 3);
		assertEquals(1000, count(buyer, ADENA));
		assertEquals(3, count(owner, good(0)));
	}

	@Test
	public void 個人商店_不正常編號不會鎖死商店() throws Exception {
		L1PcInstance owner = player();
		L1PcInstance buyer = player(1000);
		listForSale(owner, good(0), 1, 100);
		for (int order : new int[] { 99, -1 }) {
			try {
				buyFrom(buyer, owner, order, 1);
			} catch (RuntimeException e) {
				// 舊版會丟出例外
			}
			assertFalse(owner.isTradingInPrivateShop());
		}
		buyFrom(buyer, owner, 0, 1);
		assertEquals("之後仍可正常交易", 1, count(buyer, good(0)));
	}

	@Test
	public void 個人商店_正常收購() throws Exception {
		L1PcInstance owner = player(1000);
		L1PcInstance seller = player();
		listToBuy(owner, good(0), 2, 300);
		L1ItemInstance item = give(seller, good(0), 5);
		sellTo(seller, owner, item, 2, 0);
		assertEquals(600, count(seller, ADENA));
		assertEquals(3, count(seller, good(0)));
		assertEquals(3, count(owner, good(0)));
		assertTrue(owner.getBuyList().isEmpty());
	}

	@Test
	public void 個人商店_不可用其他道具冒充收購物() throws Exception {
		L1PcInstance owner = player(50000000);
		L1PcInstance seller = player();
		listToBuy(owner, 1, 1, 50000000);
		L1ItemInstance junk = give(seller, good(0), 1);
		sellTo(seller, owner, junk, 1, 0);
		assertEquals(50000000, count(owner, ADENA));
		assertEquals(0, count(seller, ADENA));
		assertEquals(1, count(seller, good(0)));
	}

	@Test
	public void 個人商店_不可用未強化的道具冒充強化品() throws Exception {
		L1PcInstance owner = player(50000000);
		L1PcInstance seller = player();
		listToBuy(owner, 1, 1, 50000000);
		owner.getInventory().getItem(owner.getBuyList().get(0).getItemObjectId()).setEnchantLevel(9);
		L1ItemInstance plain = give(seller, 1, 1);
		sellTo(seller, owner, plain, 1, 0);
		assertEquals(0, count(seller, ADENA));
	}

	@Test
	public void 個人商店_收購總價溢位時賣方不會被少付() throws Exception {
		L1PcInstance owner = player(1000);
		L1PcInstance seller = player();
		listToBuy(owner, good(0), 3, 1431655766);
		L1ItemInstance item = give(seller, good(0), 3);
		sellTo(seller, owner, item, 3, 0);
		assertEquals(3, count(seller, good(0)));
		assertFalse(owner.isTradingInPrivateShop());
	}

	private static void openShop(L1PcInstance pc, int objectId, int price, int count) throws Exception {
		new C_Shop(packet(c(0), h(1), objectId, price, count, h(0), "tradezone1"), client(pc));
	}

	@Test
	public void 個人商店_開店檢查() throws Exception {
		L1PcInstance pc = player();
		pc.setMap((short) 350);
		L1ItemInstance item = give(pc, good(0), 5);
		openShop(pc, item.getId(), 100, 5);
		assertTrue(pc.isPrivateShop());
		assertEquals(1, pc.getSellList().size());
		openShop(pc, item.getId(), 100, 5);
		assertEquals("重新開店不會重複登錄", 1, pc.getSellList().size());

		int[][] invalid = { { item.getId(), -1, 1 }, { item.getId(), 0, 1 }, { item.getId(), 100, -1 }, { item.getId(), 100, 6 }, { 12345, 100, 1 } };
		for (int[] v : invalid) {
			openShop(pc, v[0], v[1], v[2]);
			assertFalse(pc.isPrivateShop());
			assertTrue(pc.getSellList().isEmpty());
		}
	}
}
