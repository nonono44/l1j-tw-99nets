package l1j.server.test;

import static org.junit.Assert.*;

import l1j.server.server.clientpackets.*;
import l1j.server.server.datatables.AuctionBoardTable;
import l1j.server.server.datatables.CastleTable;
import l1j.server.server.datatables.HouseTable;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.Instance.L1AuctionBoardInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.templates.L1AuctionBoard;
import l1j.server.server.templates.L1Castle;
import l1j.server.server.templates.L1House;

import org.junit.Test;

/** 城堡公庫、倉庫、盟屋拍賣、血盟推薦與公告 */
public class ClanTest extends TestBase {
	private static final int CASTLE = 1;
	private static final int ITEM = 40141; // 重量 0, 可堆疊

	private static L1Castle castle(int money) {
		L1Castle castle = CastleTable.getInstance().getCastleTable(CASTLE);
		castle.setPublicMoney(money);
		return castle;
	}

	@Test
	public void 公庫_盟主正常領取與存入() throws Exception {
		L1PcInstance leader = player(100);
		clan(leader).setCastleId(CASTLE);
		L1Castle castle = castle(5000);
		new C_Drawal(packet(0, 2000), client(leader));
		assertEquals(2100, count(leader, ADENA));
		assertEquals(3000, castle.getPublicMoney());
		new C_Deposit(packet(leader.getId(), 1000), client(leader));
		assertEquals(1100, count(leader, ADENA));
		assertEquals(4000, castle.getPublicMoney());
	}

	@Test
	public void 公庫_不可超領或負數() throws Exception {
		L1PcInstance leader = player();
		clan(leader).setCastleId(CASTLE);
		L1Castle castle = castle(5000);
		for (int amount : new int[] { 5001, 1000000000, -100, Integer.MIN_VALUE, 0 }) {
			new C_Drawal(packet(0, amount), client(leader));
			assertEquals("amount=" + amount, 0, count(leader, ADENA));
			assertEquals(5000, castle.getPublicMoney());
		}
	}

	@Test
	public void 公庫與稅率_一般盟員不可使用() throws Exception {
		L1Clan clan = clan(player());
		clan.setCastleId(CASTLE);
		L1PcInstance member = player();
		join(member, clan, L1Clan.CLAN_RANK_GUARDIAN);
		L1Castle castle = castle(5000);
		castle.setTaxRate(10);
		new C_Drawal(packet(0, 1000), client(member));
		assertEquals(0, count(member, ADENA));
		assertEquals(5000, castle.getPublicMoney());
		new C_TaxRate(packet(member.getId(), c(50)), client(member));
		assertEquals(10, castle.getTaxRate());
	}

	// ---- 倉庫

	private static void withdraw(L1PcInstance pc, int type, int objectId, int count) throws Exception {
		L1NpcInstance dwarf = npc(pc, 60001, "L1Dwarf");
		new C_Result(packet(dwarf.getId(), c(type), h(1), objectId, count), client(pc));
	}

	private static void password(L1PcInstance pc, int type, int password) throws Exception {
		L1NpcInstance dwarf = npc(pc, 60001, "L1Dwarf");
		new C_WarePassword(packet(c(type), password, dwarf.getId(), h(0)), client(pc));
	}

	@Test
	public void 個人倉庫_沒有密碼時正常存取() throws Exception {
		L1PcInstance pc = player(1000);
		L1ItemInstance item = give(pc, ITEM, 10);
		withdraw(pc, 2, item.getId(), 4); // 存入
		assertEquals(6, count(pc, ITEM));
		L1ItemInstance stored = pc.getDwarfInventory().findItemId(ITEM);
		withdraw(pc, 3, stored.getId(), 3); // 領取
		assertEquals(9, count(pc, ITEM));
		assertEquals(970, count(pc, ADENA));
	}

	@Test
	public void 個人倉庫_密碼不可略過() throws Exception {
		L1PcInstance pc = player(1000);
		client(pc).getAccount().changeWarePassword(123456);
		L1ItemInstance item = pc.getDwarfInventory().storeItem(ITEM, 10);
		withdraw(pc, 3, item.getId(), 1);
		assertEquals("未輸入密碼", 0, count(pc, ITEM));
		password(pc, 1, 111111);
		withdraw(pc, 3, item.getId(), 1);
		assertEquals("密碼錯誤", 0, count(pc, ITEM));
		password(pc, 1, 123456);
		withdraw(pc, 3, item.getId(), 1);
		assertEquals("密碼正確", 1, count(pc, ITEM));
		withdraw(pc, 3, item.getId(), 1);
		assertEquals("每次都要輸入", 1, count(pc, ITEM));
	}

	@Test
	public void 倉庫密碼_不可無限嘗試() throws Exception {
		L1PcInstance pc = player(1000);
		client(pc).getAccount().changeWarePassword(123456);
		L1ItemInstance item = pc.getDwarfInventory().storeItem(ITEM, 10);
		for (int i = 0; i < 5; i++) {
			password(pc, 1, i + 1);
		}
		password(pc, 1, 123456);
		withdraw(pc, 3, item.getId(), 1);
		assertEquals(0, count(pc, ITEM));
	}

	private static void openClanWarehouse(L1PcInstance pc) throws Exception {
		L1NpcInstance dwarf = npc(pc, 60001, "L1Dwarf");
		new C_NPCAction(packet(dwarf.getId(), "retrieve-pledge"), client(pc));
	}

	@Test
	public void 血盟倉庫_階級限制() throws Exception {
		L1Clan clan = clan(player());
		L1ItemInstance item = clan.getDwarfForClanInventory().storeItem(ITEM, 10);
		L1PcInstance member = player(1000);
		join(member, clan, L1Clan.CLAN_RANK_PUBLIC);
		openClanWarehouse(member);
		withdraw(member, 5, item.getId(), 5);
		assertEquals(0, count(member, ITEM));

		L1PcInstance guardian = player(1000);
		join(guardian, clan, L1Clan.CLAN_RANK_GUARDIAN);
		withdraw(guardian, 5, item.getId(), 5);
		assertEquals("必須先經由 NPC 開啟", 0, count(guardian, ITEM));
		openClanWarehouse(guardian);
		withdraw(guardian, 5, item.getId(), 5);
		assertEquals(5, count(guardian, ITEM));
		assertEquals("領取後釋放使用權", 0, clan.getWarehouseUsingChar());
	}

	@Test
	public void 血盟倉庫_使用中時其他人不可領取() throws Exception {
		L1Clan clan = clan(player());
		L1ItemInstance item = clan.getDwarfForClanInventory().storeItem(ITEM, 10);
		L1PcInstance a = player(1000);
		L1PcInstance b = player(1000);
		join(a, clan, L1Clan.CLAN_RANK_GUARDIAN);
		join(b, clan, L1Clan.CLAN_RANK_GUARDIAN);
		openClanWarehouse(a);
		openClanWarehouse(b);
		L1NpcInstance dwarf = npc(b, 60001, "L1Dwarf");
		new C_Result(packet(dwarf.getId(), c(5), h(0)), client(b)); // 取消, 不可解除他人的使用權
		assertEquals(a.getId(), clan.getWarehouseUsingChar());
		withdraw(b, 5, item.getId(), 1);
		assertEquals(0, count(b, ITEM));
		withdraw(a, 5, item.getId(), 1);
		assertEquals(1, count(a, ITEM));
	}

	// ---- 盟屋拍賣

	private static L1House freeHouse() throws Exception {
		int id = Integer.parseInt(queryString("SELECT house_id FROM house ORDER BY house_id LIMIT 1"));
		execute("DELETE FROM board_auction WHERE house_id=" + id);
		L1House house = HouseTable.getInstance().getHouseTable(id);
		house.setOnSale(false);
		return house;
	}

	private static L1AuctionBoard board(L1House house) {
		return new AuctionBoardTable().getAuctionBoardTable(house.getHouseId());
	}

	private static void sellHouse(L1PcInstance pc, L1House house, int price) throws Exception {
		L1NpcInstance keeper = npc(pc, house.getKeeperId(), "L1Housekeeper");
		new C_Amount(packet(keeper.getId(), price, c(0), "agsell " + house.getHouseId()), client(pc));
	}

	private static void bid(L1PcInstance pc, L1House house, int price) throws Exception {
		L1NpcInstance npc = place(pc, new L1AuctionBoardInstance(template(81161, "L1AuctionBoard")));
		new C_Amount(packet(npc.getId(), price, c(0), "agapply " + house.getHouseId()), client(pc));
	}

	@Test
	public void 拍賣_只有屋主可以上架() throws Exception {
		L1House house = freeHouse();
		L1PcInstance other = player();
		sellHouse(other, house, 200000);
		L1PcInstance otherLeader = player();
		clan(otherLeader);
		sellHouse(otherLeader, house, 200000);
		assertNull(board(house));
		assertFalse(house.isOnSale());

		L1PcInstance owner = player();
		clan(owner).setHouseId(house.getHouseId());
		sellHouse(owner, house, 1); // 低於下限
		assertNull(board(house));
		sellHouse(owner, house, 200000);
		assertEquals(owner.getName(), board(house).getOldOwner());
		assertEquals(200000, board(house).getPrice());
		assertTrue(house.isOnSale());
	}

	@Test
	public void 拍賣_出價必須高於目前價格() throws Exception {
		L1House house = freeHouse();
		L1PcInstance owner = player();
		clan(owner).setHouseId(house.getHouseId());
		sellHouse(owner, house, 200000);

		L1PcInstance a = player(1000000);
		clan(a);
		bid(a, house, 199999);
		assertEquals("低於底價", 0, board(house).getBidderId());
		bid(a, house, 200000);
		assertEquals(a.getId(), board(house).getBidderId());
		assertEquals(800000, count(a, ADENA));

		L1PcInstance b = player(1000000);
		clan(b);
		bid(b, house, 1);
		bid(b, house, 200000);
		assertEquals("不可低價搶標", a.getId(), board(house).getBidderId());
		assertEquals(1000000, count(b, ADENA));
		bid(b, house, 300000);
		assertEquals(b.getId(), board(house).getBidderId());
		assertEquals("退還前一位的金幣", 1000000, count(a, ADENA));

		L1PcInstance noClan = player(1000000);
		bid(noClan, house, 500000);
		assertEquals("不是盟主", b.getId(), board(house).getBidderId());
	}

	// ---- 血盟推薦、公告

	private static int apply(L1PcInstance pc, L1Clan clan) throws Exception {
		new C_PledgeRecommendation(packet(c(5), clan.getClanId()), client(pc));
		return Integer.parseInt(queryString("SELECT id FROM clan_recommend_apply WHERE char_name='" + pc.getName() + "'"));
	}

	private static void review(L1PcInstance pc, int index, int type) throws Exception {
		try {
			new C_PledgeRecommendation(packet(c(6), index, c(type)), client(pc));
		} catch (NullPointerException e) {
			// 舊版沒有血盟時會丟出例外
		}
	}

	private static String applied(int index) throws Exception {
		return queryString("SELECT id FROM clan_recommend_apply WHERE id=" + index);
	}

	@Test
	public void 推薦_只有招收權限可以審核自己血盟的申請() throws Exception {
		L1PcInstance leader = player();
		L1Clan clan = clan(leader);
		L1PcInstance member = player();
		join(member, clan, L1Clan.CLAN_RANK_PUBLIC);
		L1PcInstance otherLeader = player();
		clan(otherLeader);
		L1PcInstance applicant = player();
		int index = apply(applicant, clan);

		review(member, index, 1);
		assertEquals("一般盟員", 0, applicant.getClanid());
		review(otherLeader, index, 1);
		assertEquals("其他血盟的君主", 0, applicant.getClanid());
		review(member, index, 2);
		review(otherLeader, index, 3);
		assertNotNull("不可刪除他人的申請", applied(index));

		review(leader, index, 1);
		assertEquals(clan.getClanId(), applicant.getClanid());
		assertEquals(L1Clan.CLAN_RANK_PUBLIC, applicant.getClanRank());
		assertNull("接受後移除申請", applied(index));
	}

	@Test
	public void 推薦_申請人可以刪除自己的申請() throws Exception {
		L1PcInstance applicant = player();
		int index = apply(applicant, clan(player()));
		review(applicant, index, 1);
		assertEquals("不可自己接受自己", 0, applicant.getClanid());
		review(applicant, index, 3);
		assertNull(applied(index));
	}

	@Test
	public void 推薦登錄與公告_只有君主級() throws Exception {
		L1PcInstance leader = player();
		L1Clan clan = clan(leader);
		L1PcInstance member = player();
		join(member, clan, L1Clan.CLAN_RANK_PUBLIC);
		String count = "SELECT COUNT(*) FROM clan_recommend_record WHERE clan_id=" + clan.getClanId();

		new C_PledgeRecommendation(packet(c(0), c(1), "msg"), client(member));
		assertEquals("0", queryString(count));
		new C_PledgeRecommendation(packet(c(0), c(1), "msg"), client(leader));
		assertEquals("1", queryString(count));
		new C_PledgeRecommendation(packet(c(1)), client(member));
		assertEquals("1", queryString(count));

		new C_PledgeContent(packet(c(15), "hello"), client(leader));
		assertEquals("hello", clan.getAnnouncement());
		new C_PledgeContent(packet(c(15), "hacked"), client(member));
		assertEquals("hello", clan.getAnnouncement());
	}
}
