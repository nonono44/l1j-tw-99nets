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

import l1j.server.server.ClientThread;
import l1j.server.server.datatables.CastleTable;
import l1j.server.server.datatables.ItemTable;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1Inventory;
import l1j.server.server.model.L1World;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.identity.L1ItemId;
import l1j.server.server.serverpackets.S_ServerMessage;
import l1j.server.server.templates.L1Castle;

// Referenced classes of package l1j.server.server.clientpackets:
// ClientBasePacket

/**
 * TODO: 處理收到由客戶端傳來取得城堡稅收的封包(?)
 */
public class C_Drawal extends ClientBasePacket {

	private static final String C_DRAWAL = "[C] C_Drawal";

	public C_Drawal(byte abyte0[], ClientThread clientthread) throws Exception {
		super(abyte0);
		
		L1PcInstance pc = clientthread.getActiveChar();
		if (pc == null) {
			return;
		}
		
		readD();
		int j = readD();
		if (j <= 0) {
			return;
		}
		
		L1Clan clan = L1World.getInstance().getClan(pc.getClanname());
		if (clan != null) {
			if (pc.getId() != clan.getLeaderId()) { // 只有盟主可以領取城堡公庫
				pc.sendPackets(new S_ServerMessage(518));
				return;
			}
			int castle_id = clan.getCastleId();
			if (castle_id != 0) {
				L1Castle l1castle = CastleTable.getInstance().getCastleTable(castle_id);
				L1ItemInstance item = ItemTable.getInstance().createItem(L1ItemId.ADENA);
				if (item != null) {
					synchronized (l1castle) {
						int money = l1castle.getPublicMoney();
						if (money < j) { // 公庫餘額不足
							pc.sendPackets(new S_ServerMessage(189));
							return;
						}
						if (pc.getInventory().checkAddItem(item, j) != L1Inventory.OK) {
							return;
						}
						l1castle.setPublicMoney(money - j);
						CastleTable.getInstance().updateCastle(l1castle);
						pc.getInventory().storeItem(L1ItemId.ADENA, j);
					}
					pc.sendPackets(new S_ServerMessage(143, "$457", "$4" + " (" + j + ")")); // \f1%0%s
																								// 給你
																								// %1%o
																								// 。
				}
			}
		}
	}

	@Override
	public String getType() {
		return C_DRAWAL;
	}

}
