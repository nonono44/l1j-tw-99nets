/**
 *                            License
 * THE WORK (AS DEFINED BELOW) IS PROVIDED UNDER THE TERMS OF THIS  
 * CREATIVE COMMONS PUBLIC LICENSE ("CCPL" OR "LICENSE"). 
 * THE WORK IS PROTECTED BY COPYRIGHT AND/OR OTHER APPLICABLE LAW.  
 * ANY USE OF THE WORK OTHER THAN AS AUTHORIZED UNDER THIS LICENSE OR  
 * COPYRIGHT LAW IS PROHIBITED.
 * 
 * BY EXERCISING ANY RIGHTS TO THE WORK PROVIDED HERE, YOU ACCEPT AND  
 * AGREE TO BE BOUND BY THE TERMS OF THIS LICENSE. TO THE EXTENT THIS LICENSE  
 * MAY BE CONSIDERED TO BE A CONTRACT, THE LICENSOR GRANTS YOU THE RIGHTS CONTAINED 
 * HERE IN CONSIDERATION OF YOUR ACCEPTANCE OF SUCH TERMS AND CONDITIONS.
 * 
 */
package l1j.server.server.clientpackets;

import java.util.List;

import l1j.server.server.ClientThread;
import l1j.server.server.datatables.NpcTable;
import l1j.server.server.datatables.PetTable;
import l1j.server.server.datatables.ShopTable;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1Inventory;
import l1j.server.server.model.L1Object;
import l1j.server.server.model.L1World;
import l1j.server.server.model.Instance.L1DollInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1PetInstance;
import l1j.server.server.model.identity.L1ItemId;
import l1j.server.server.model.shop.L1Shop;
import l1j.server.server.model.shop.L1ShopBuyOrderList;
import l1j.server.server.model.shop.L1ShopSellOrderList;
import l1j.server.server.serverpackets.S_ServerMessage;
import l1j.server.server.templates.L1Npc;
import l1j.server.server.templates.L1Pet;
import l1j.server.server.templates.L1PrivateShopBuyList;
import l1j.server.server.templates.L1PrivateShopSellList;

/**
 * TODO 翻譯，好多 處理收到由客戶端傳來取得結果的封包
 */
public class C_Result extends ClientBasePacket {

	private static final String C_RESULT = "[C] C_Result";

	public C_Result(byte abyte0[], ClientThread clientthread) throws Exception {
		super(abyte0);
		
		L1PcInstance pc = clientthread.getActiveChar();
		if (pc == null) {
			return;
		}
		
		int npcObjectId = readD();
		int resultType = readC();
		int size = readH();
		
		int level = pc.getLevel();

		int npcId = 0;
		String npcImpl = "";
		boolean isPrivateShop = false;
		boolean tradable = true;
		L1Object findObject = L1World.getInstance().findObject(npcObjectId);
		if (findObject != null) {
			int diffLocX = Math.abs(pc.getX() - findObject.getX());
			int diffLocY = Math.abs(pc.getY() - findObject.getY());
			// 5格以上的距離視為無效要求
			if ((diffLocX > 5) || (diffLocY > 5)) {
				return;
			}
			if (findObject instanceof L1NpcInstance) {
				L1NpcInstance targetNpc = (L1NpcInstance) findObject;
				npcId = targetNpc.getNpcTemplate().get_npcId();
				npcImpl = targetNpc.getNpcTemplate().getImpl();
			} else if (findObject instanceof L1PcInstance) {
				isPrivateShop = true;
			}
		}

		if ((resultType == 0) && (size != 0) && npcImpl.equalsIgnoreCase("L1Merchant")) { // 買道具
			L1Shop shop = ShopTable.getInstance().get(npcId);
			if (shop == null) {
				return;
			}
			L1ShopBuyOrderList orderList = shop.newBuyOrderList();
			for (int i = 0; i < size; i++) {
				orderList.add(readD(), readD());
			}
			shop.sellItems(pc, orderList);
		} else if ((resultType == 1) && (size != 0) && npcImpl.equalsIgnoreCase("L1Merchant")) { // 賣道具
			L1Shop shop = ShopTable.getInstance().get(npcId);
			if (shop == null) {
				return;
			}
			L1ShopSellOrderList orderList = shop.newSellOrderList(pc);
			for (int i = 0; i < size; i++) {
				orderList.add(readD(), readD());
			}
			shop.buyItems(orderList);
		} else if ((resultType == 2) && (size != 0) && npcImpl.equalsIgnoreCase("L1Dwarf") && (level >= 5)) { // 自己的倉庫
			int objectId, count;
			for (int i = 0; i < size; i++) {
				tradable = true;
				objectId = readD();
				count = readD();
				L1Object object = pc.getInventory().getItem(objectId);
				L1ItemInstance item = (L1ItemInstance) object;
				if (item == null) {
					continue;
				}
				if (!item.getItem().isTradable()) {
					tradable = false;
					pc.sendPackets(new S_ServerMessage(210, item.getItem().getName())); // \f1%0は捨てたりまたは他人に讓ることができません。
				}
				for (L1NpcInstance petNpc : pc.getPetList().values()) {
					if (petNpc instanceof L1PetInstance) {
						L1PetInstance pet = (L1PetInstance) petNpc;
						if (item.getId() == pet.getItemObjId()) {
							tradable = false;
							// \f1%0は捨てたりまたは他人に讓ることができません。
							pc.sendPackets(new S_ServerMessage(210, item.getItem().getName()));
							break;
						}
					}
				}
				for (L1DollInstance doll : pc.getDollList().values()) {
					if (item.getId() == doll.getItemObjId()) {
						tradable = false;
						pc.sendPackets(new S_ServerMessage(1181)); // 該当のマジックドールは現在使用中です。
						break;
					}
				}
				if (pc.getDwarfInventory().checkAddItemToWarehouse(item, count,L1Inventory.WAREHOUSE_TYPE_PERSONAL) == L1Inventory.SIZE_OVER) {
					pc.sendPackets(new S_ServerMessage(75)); // \f1これ以上ものを置く場所がありません。
					break;
				}
				if (tradable) {
					pc.getInventory().tradeItem(objectId, count,pc.getDwarfInventory());
					pc.turnOnOffLight();
				}
			}

			// 強制儲存一次身上道具, 避免角色背包內的物品未正常寫入導致物品複製的問題
			pc.saveInventory();
		} else if ((resultType == 3) && (size != 0)
				&& npcImpl.equalsIgnoreCase("L1Dwarf") && (level >= 5)) { // 從倉庫取出東西
			if (!checkWarehousePassword(clientthread, pc)) {
				return;
			}
			int objectId, count;
			L1ItemInstance item;
			for (int i = 0; i < size; i++) {
				objectId = readD();
				count = readD();
				item = pc.getDwarfInventory().getItem(objectId);
				if (pc.getInventory().checkAddItem(item, count) == L1Inventory.OK) // 檢查重量與容量
				{
					if (pc.getInventory().consumeItem(L1ItemId.ADENA, 30)) {
						pc.getDwarfInventory().tradeItem(item, count,pc.getInventory());
					} else {
						pc.sendPackets(new S_ServerMessage(189)); // \f1アデナが不足しています。
						break;
					}
				} else {
					pc.sendPackets(new S_ServerMessage(270)); // \f1持っているものが重くて取引できません。
					break;
				}
			}
		} else if ((resultType == 4) && (size != 0) && npcImpl.equalsIgnoreCase("L1Dwarf") && (level >= 5)) { // 儲存道具到血盟倉庫
			int objectId, count;
			if (pc.getClanid() != 0) { // 有血盟
				for (int i = 0; i < size; i++) {
					tradable = true;
					objectId = readD();
					count = readD();
					L1Clan clan = L1World.getInstance().getClan(pc.getClanname());
					L1Object object = pc.getInventory().getItem(objectId);
					L1ItemInstance item = (L1ItemInstance) object;
					if (item == null) {
						continue;
					}
					if (clan != null) {
						if (!item.getItem().isTradable()) {
							tradable = false;
							pc.sendPackets(new S_ServerMessage(210, item.getItem().getName())); // \f1%0は捨てたりまたは他人に讓ることができません。
						}
						if (item.getBless() >= 128) { // 被封印的裝備
							tradable = false;
							pc.sendPackets(new S_ServerMessage(210, item.getItem().getName())); // \f1%0は捨てたりまたは他人に讓ることができません。
						}
						for (L1NpcInstance petNpc : pc.getPetList().values()) {
							if (petNpc instanceof L1PetInstance) {
								L1PetInstance pet = (L1PetInstance) petNpc;
								if (item.getId() == pet.getItemObjId()) {
									tradable = false;
									// \f1%0は捨てたりまたは他人に讓ることができません。
									pc.sendPackets(new S_ServerMessage(210, item.getItem().getName()));
									break;
								}
							}
						}
						for (L1DollInstance doll : pc.getDollList().values()) {
							if (item.getId() == doll.getItemObjId()) {
								tradable = false;
								pc.sendPackets(new S_ServerMessage(1181)); // 該当のマジックドールは現在使用中です。
								break;

							}
						}
						if (clan.getDwarfForClanInventory().checkAddItemToWarehouse(item, count,L1Inventory.WAREHOUSE_TYPE_CLAN) == L1Inventory.SIZE_OVER) {
							pc.sendPackets(new S_ServerMessage(75)); // \f1これ以上ものを置く場所がありません。
							break;
						}
						if (tradable) {
							pc.getInventory().tradeItem(objectId, count, clan.getDwarfForClanInventory());
							clan.getDwarfForClanInventory().writeHistory(pc, item, count, 0); // 血盟倉庫存入紀錄
							pc.turnOnOffLight();
						}
					}
				}

				// 強制儲存一次身上道具, 避免角色背包內的物品未正常寫入導致物品複製的問題
				pc.saveInventory();
			} else {
				pc.sendPackets(new S_ServerMessage(208)); // \f1血盟倉庫を使用するには血盟に加入していなくてはなりません。
			}
		} else if ((resultType == 5) && (size != 0)
				&& npcImpl.equalsIgnoreCase("L1Dwarf") && (level >= 5)) { // 從克萊因血盟倉庫中取出道具
			int objectId, count;
			L1ItemInstance item;

			L1Clan clan = L1World.getInstance().getClan(pc.getClanname());
			if (clan != null) {
				// 必須先經由倉庫 NPC(階級、密碼檢查)取得血盟倉庫的使用權
				if (clan.getWarehouseUsingChar() != pc.getId() || !L1Clan.canUseClanWarehouse(pc.getClanRank())) {
					pc.sendPackets(new S_ServerMessage(728));
					return;
				}
				for (int i = 0; i < size; i++) {
					objectId = readD();
					count = readD();
					item = clan.getDwarfForClanInventory().getItem(objectId);
					if (pc.getInventory().checkAddItem(item, count) == L1Inventory.OK) { // 容量重量確認及びメッセージ送信
						if (pc.getInventory().consumeItem(L1ItemId.ADENA, 30)) {
							clan.getDwarfForClanInventory().tradeItem(item,count, pc.getInventory());
						} else {
							pc.sendPackets(new S_ServerMessage(189)); // \f1アデナが不足しています。
							break;
						}
					} else {
						pc.sendPackets(new S_ServerMessage(270)); // \f1持っているものが重くて取引できません。
						break;
					}
					clan.getDwarfForClanInventory().writeHistory(pc, item, count, 1); // 血盟倉庫領出紀錄
				}
				clan.setWarehouseUsingChar(0); // クラン倉庫のロックを解除
			}
		} else if ((resultType == 5) && (size == 0) && npcImpl.equalsIgnoreCase("L1Dwarf")) { // クラン倉庫から取り出し中にCancel、または、ESCキー
			L1Clan clan = L1World.getInstance().getClan(pc.getClanname());
			if (clan != null && clan.getWarehouseUsingChar() == pc.getId()) {
				clan.setWarehouseUsingChar(0); // クラン倉庫のロックを解除
			}
		} else if ((resultType == 8) && (size != 0)
				&& npcImpl.equalsIgnoreCase("L1Dwarf") && (level >= 5)
				&& pc.isElf()) { // 自分のエルフ倉庫に格納
			int objectId, count;
			for (int i = 0; i < size; i++) {
				tradable = true;
				objectId = readD();
				count = readD();
				L1Object object = pc.getInventory().getItem(objectId);
				L1ItemInstance item = (L1ItemInstance) object;
				if (item == null) {
					continue;
				}
				if (!item.getItem().isTradable()) {
					tradable = false;
					pc.sendPackets(new S_ServerMessage(210, item.getItem().getName())); // \f1%0は捨てたりまたは他人に讓ることができません。
				}
				for (L1NpcInstance petNpc : pc.getPetList().values()) {
					if (petNpc instanceof L1PetInstance) {
						L1PetInstance pet = (L1PetInstance) petNpc;
						if (item.getId() == pet.getItemObjId()) {
							tradable = false;
							// \f1%0は捨てたりまたは他人に讓ることができません。
							pc.sendPackets(new S_ServerMessage(210, item.getItem().getName()));
							break;
						}
					}
				}
				for (L1DollInstance doll : pc.getDollList().values()) {
					if (item.getId() == doll.getItemObjId()) {
						tradable = false;
						pc.sendPackets(new S_ServerMessage(1181)); // 該当のマジックドールは現在使用中です。
						break;
					}
				}
				if (pc.getDwarfForElfInventory().checkAddItemToWarehouse(item, count, L1Inventory.WAREHOUSE_TYPE_PERSONAL) == L1Inventory.SIZE_OVER) {
					pc.sendPackets(new S_ServerMessage(75)); // \f1これ以上ものを置く場所がありません。
					break;
				}
				if (tradable) {
					pc.getInventory().tradeItem(objectId, count,
							pc.getDwarfForElfInventory());
					pc.turnOnOffLight();
				}
			}

			// 強制儲存一次身上道具, 避免角色背包內的物品未正常寫入導致物品複製的問題
			pc.saveInventory();
		} else if ((resultType == 9) && (size != 0)
				&& npcImpl.equalsIgnoreCase("L1Dwarf") && (level >= 5)
				&& pc.isElf()) { // 自分のエルフ倉庫から取り出し
			if (!checkWarehousePassword(clientthread, pc)) {
				return;
			}
			int objectId, count;
			L1ItemInstance item;
			for (int i = 0; i < size; i++) {
				objectId = readD();
				count = readD();
				item = pc.getDwarfForElfInventory().getItem(objectId);
				if (pc.getInventory().checkAddItem(item, count) == L1Inventory.OK) { // 容量重量確認及びメッセージ送信
					if (pc.getInventory().consumeItem(40494, 2)) { // ミスリル
						pc.getDwarfForElfInventory().tradeItem(item, count,
								pc.getInventory());
					} else {
						pc.sendPackets(new S_ServerMessage(337, "$767")); // \f1%0が不足しています。
						break;
					}
				} else {
					pc.sendPackets(new S_ServerMessage(270)); // \f1持っているものが重くて取引できません。
					break;
				}
			}
		} else if ((resultType == 0) && (size != 0) && isPrivateShop) { // 個人商店からアイテム購入
			buyFromPrivateShop(pc, (L1PcInstance) findObject, size);
		} else if ((resultType == 1) && (size != 0) && isPrivateShop) { // 個人商店にアイテム売却
			sellToPrivateShop(pc, (L1PcInstance) findObject, size);
		} else if ((resultType == 12) && (size != 0)
				&& npcImpl.equalsIgnoreCase("L1Merchant")) { // 領取寵物
			int petCost, petCount, divisor, itemObjectId, itemCount = 0;
			boolean chackAdena = true;

			for (int i = 0; i < size; i++) {
				petCost = 0;
				petCount = 0;
				divisor = 6;
				itemObjectId = readD();
				itemCount = readD();

				if (itemCount == 0) {
					continue;
				}
				for (L1NpcInstance petNpc : pc.getPetList().values()) 
					petCost += petNpc.getPetcost();

				int charisma = pc.getCha();
				if (pc.isCrown()) { // 王族
					charisma += 6;
				} else if (pc.isElf()) { // 妖精
					charisma += 12;
				} else if (pc.isWizard()) { // 法師
					charisma += 6;
				} else if (pc.isDarkelf()) { // 黑暗妖精
					charisma += 6;
				} else if (pc.isDragonKnight()) { // 龍騎士
					charisma += 6;
				} else if (pc.isIllusionist()) { // 幻術師
					charisma += 6;
				}

				if (!pc.getInventory().consumeItem(L1ItemId.ADENA, 115)) {
					chackAdena = false;
				}
				L1Pet l1pet = PetTable.getInstance().getTemplate(itemObjectId);
				if (l1pet != null && chackAdena) {
					npcId = l1pet.get_npcid();
					charisma -= petCost;
					if ((npcId == 45313) || (npcId == 45710 // タイガー、バトルタイガー
							) || (npcId == 45711) || (npcId == 45712)) { // 紀州犬の子犬、紀州犬
						divisor = 12;
					} else {
						divisor = 6;
					}
					petCount = charisma / divisor;
					if (petCount <= 0) {
						pc.sendPackets(new S_ServerMessage(489)); // 你無法一次控制那麼多寵物。
						return;
					}
					L1Npc npcTemp = NpcTable.getInstance().getTemplate(npcId);
					L1PetInstance pet = new L1PetInstance(npcTemp, pc, l1pet);
					pet.setPetcost(divisor);
				}
			}
			if (!chackAdena) {
				pc.sendPackets(new S_ServerMessage(189)); // \f1金幣不足。
			}
		}
	}

	/**
	 * 從其他玩家的個人商店購買道具
	 */
	private void buyFromPrivateShop(L1PcInstance pc, L1PcInstance targetPc, int size) {
		if (pc == targetPc) {
			return;
		}
		List<L1PrivateShopSellList> sellList = targetPc.getSellList();
		synchronized (sellList) {
			if (!targetPc.isPrivateShop() || targetPc.isTradingInPrivateShop()) {
				return;
			}
			// 有道具賣完, 與瀏覽中的清單不同
			if (pc.getPartnersPrivateShopItemCount() != sellList.size()) {
				return;
			}
			targetPc.setTradingInPrivateShop(true);
			boolean[] soldOut = new boolean[sellList.size()];
			try {
				for (int i = 0; i < size; i++) {
					int order = readD();
					int count = readD();
					if ((order < 0) || (order >= sellList.size())) { // 不正常的編號
						break;
					}
					L1PrivateShopSellList pssl = sellList.get(order);
					L1ItemInstance item = targetPc.getInventory().getItem(pssl.getItemObjectId());
					if (item == null) {
						continue;
					}
					count = Math.min(count, pssl.getSellTotalCount() - pssl.getSellCount());
					if (count <= 0) {
						continue;
					}
					if (!isPrivateShopTradable(targetPc, item, count)) {
						continue;
					}
					if (!exchange(targetPc, pc, item, count, pssl.getSellPrice(), pc)) {
						break;
					}
					String message = item.getItem().getName() + " (" + String.valueOf(count) + ")";
					targetPc.sendPackets(new S_ServerMessage(877, pc.getName(), message));
					pssl.setSellCount(count + pssl.getSellCount());
					soldOut[order] = pssl.getSellCount() >= pssl.getSellTotalCount();
				}
			} finally {
				// 從清單末端移除賣完的道具
				for (int i = soldOut.length - 1; i >= 0; i--) {
					if (soldOut[i]) {
						sellList.remove(i);
					}
				}
				targetPc.setTradingInPrivateShop(false);
			}
		}
	}

	/**
	 * 把道具賣給其他玩家的個人商店
	 */
	private void sellToPrivateShop(L1PcInstance pc, L1PcInstance targetPc, int size) {
		if (pc == targetPc) {
			return;
		}
		List<L1PrivateShopBuyList> buyList = targetPc.getBuyList();
		synchronized (targetPc.getSellList()) { // 與購買、開關商店使用同一把鎖
			if (!targetPc.isPrivateShop() || targetPc.isTradingInPrivateShop()) {
				return;
			}
			targetPc.setTradingInPrivateShop(true);
			boolean[] completed = new boolean[buyList.size()];
			try {
				for (int i = 0; i < size; i++) {
					int itemObjectId = readD();
					int count = readCH();
					int order = readC();
					if (order >= buyList.size()) { // 不正常的編號
						break;
					}
					L1ItemInstance item = pc.getInventory().getItem(itemObjectId);
					if (item == null) {
						continue;
					}
					L1PrivateShopBuyList psbl = buyList.get(order);
					// 必須與店主想收購的道具相同
					L1ItemInstance wanted = targetPc.getInventory().getItem(psbl.getItemObjectId());
					if ((wanted == null) || (wanted.getItemId() != item.getItemId())
							|| (wanted.getEnchantLevel() != item.getEnchantLevel())) {
						continue;
					}
					count = Math.min(count, psbl.getBuyTotalCount() - psbl.getBuyCount());
					if (count <= 0) {
						continue;
					}
					if (!isPrivateShopTradable(pc, item, count)) {
						continue;
					}
					if (!exchange(pc, targetPc, item, count, psbl.getBuyPrice(), pc)) {
						break;
					}
					psbl.setBuyCount(count + psbl.getBuyCount());
					completed[order] = psbl.getBuyCount() >= psbl.getBuyTotalCount();
				}
			} finally {
				// 從清單末端移除收購完成的道具
				for (int i = completed.length - 1; i >= 0; i--) {
					if (completed[i]) {
						buyList.remove(i);
					}
				}
				targetPc.setTradingInPrivateShop(false);
			}
		}
	}

	/**
	 * 道具是否可在個人商店交易
	 */
	private boolean isPrivateShopTradable(L1PcInstance owner, L1ItemInstance item, int count) {
		if (item.isEquipped() || (item.getBless() >= 128) || !item.getItem().isTradable()) {
			return false;
		}
		if (item.getCount() < count) {
			return false;
		}
		for (L1NpcInstance petNpc : owner.getPetList().values()) {
			if ((petNpc instanceof L1PetInstance) && (((L1PetInstance) petNpc).getItemObjId() == item.getId())) {
				return false;
			}
		}
		for (L1DollInstance doll : owner.getDollList().values()) {
			if (doll.getItemObjId() == item.getId()) {
				return false;
			}
		}
		return true;
	}

	/**
	 * 以道具交換金幣, 先付款再交貨
	 * 
	 * @param messageTo 交易失敗時接收訊息的玩家
	 * @return 交易是否完成
	 */
	private boolean exchange(L1PcInstance seller, L1PcInstance buyer, L1ItemInstance item, int count,
			int unitPrice, L1PcInstance messageTo) {
		long price = (long) unitPrice * count;
		if ((unitPrice <= 0) || (price > L1Inventory.MAX_AMOUNT)
				|| (seller.getInventory().countItems(L1ItemId.ADENA) + price > L1Inventory.MAX_AMOUNT)) {
			messageTo.sendPackets(new S_ServerMessage(904, "2000000000")); // 総販売価格は%dアデナを超過できません。
			return false;
		}
		if (buyer.getInventory().checkAddItem(item, count) != L1Inventory.OK) { // 檢查容量與重量
			messageTo.sendPackets(new S_ServerMessage(messageTo == buyer ? 270 : 271));
			return false;
		}
		L1ItemInstance adena = buyer.getInventory().findItemId(L1ItemId.ADENA);
		if ((adena == null) || (buyer.getInventory().tradeItem(adena, (int) price, seller.getInventory()) == null)) {
			buyer.sendPackets(new S_ServerMessage(189)); // \f1アデナが不足しています。
			return false;
		}
		if (seller.getInventory().tradeItem(item, count, buyer.getInventory()) == null) {
			// 道具在付款後已經不在, 退還金幣
			seller.getInventory().tradeItem(seller.getInventory().findItemId(L1ItemId.ADENA), (int) price, buyer.getInventory());
			return false;
		}
		return true;
	}

	/**
	 * 有設定倉庫密碼時, 必須先輸入正確的密碼。每次輸入只能領取一次。
	 */
	private boolean checkWarehousePassword(ClientThread client, L1PcInstance pc) {
		if ((client.getAccount() != null) && (client.getAccount().getWarePassword() > 0) && !pc.isWarehouseUnlocked()) {
			pc.sendPackets(new S_ServerMessage(835)); // 密碼錯誤
			return false;
		}
		pc.setWarehouseUnlocked(false);
		return true;
	}

	@Override
	public String getType() {
		return C_RESULT;
	}

}
