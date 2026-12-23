package l1j.server.test;

import static org.junit.Assert.*;

import l1j.server.server.clientpackets.C_CharReset;
import l1j.server.server.clientpackets.C_DeleteChar;
import l1j.server.server.model.L1World;
import l1j.server.server.model.Instance.L1PcInstance;

import org.junit.Test;

/** 能力重置、刪除角色 */
public class CharacterTest extends TestBase {

	private static void reset(L1PcInstance pc, int... values) throws Exception {
		Object[] v = new Object[values.length];
		for (int i = 0; i < v.length; i++) {
			v[i] = c(values[i]);
		}
		new C_CharReset(packet(v), client(pc));
	}

	/** 與 C_NPCAction 進入重置時相同的狀態 */
	private static L1PcInstance enterReset(int maxLevel) throws Exception {
		L1PcInstance pc = player();
		pc.setTempMaxLevel(maxLevel);
		pc.setTempLevel(1);
		pc.setInCharReset(true);
		return pc;
	}

	private static int total(L1PcInstance pc) {
		return pc.getBaseStr() + pc.getBaseInt() + pc.getBaseWis() + pc.getBaseDex() + pc.getBaseCon() + pc.getBaseCha();
	}

	// 順序: 力 智 精 敏 體 魅, 王族合計 75
	private static final int[] VALID = { 1, 20, 10, 11, 10, 11, 13 };

	@Test
	public void 重置_未進入重置狀態時無效() throws Exception {
		L1PcInstance pc = player();
		int before = total(pc);
		try {
			reset(pc, 1, 126, 126, 126, 126, 126, 126);
			reset(pc, 2, 1);
			reset(pc, 3, 126, 126, 126, 126, 126, 126);
		} catch (RuntimeException e) {
			// 舊版會丟出例外
		}
		assertEquals(before, total(pc));
		assertEquals(20, pc.getLevel());
	}

	@Test
	public void 重置_初始點數必須合法() throws Exception {
		L1PcInstance pc = enterReset(20);
		int before = total(pc);
		reset(pc, 1, 126, 126, 126, 126, 126, 126);
		reset(pc, 1, 21, 10, 11, 10, 11, 13); // 總和 76
		reset(pc, 1, 12, 14, 12, 12, 12, 13); // 力量低於職業下限
		assertEquals(before, total(pc));
		assertEquals(20, pc.getBaseStr());
	}

	@Test
	public void 重置_必須先配置初始點數() throws Exception {
		L1PcInstance pc = enterReset(20);
		int hp = pc.getBaseMaxHp();
		reset(pc, 2, 7);
		assertEquals("不可在原本的 HP 上重複升級", hp, pc.getBaseMaxHp());
	}

	@Test
	public void 重置_正常流程到52級() throws Exception {
		L1PcInstance pc = enterReset(52);
		reset(pc, VALID);
		assertEquals(75, total(pc));
		for (int i = 0; i < 5; i++) {
			reset(pc, 2, 7); // +10
		}
		assertEquals(51, pc.getTempLevel());
		reset(pc, 2, 1); // 51 級的點數給力量
		assertEquals(52, pc.getTempLevel());
		reset(pc, 2, 8, 5); // 52 級的點數給體質, 完成
		assertEquals(21, pc.getBaseStr());
		assertEquals(12, pc.getBaseCon());
		assertEquals(77, total(pc));
		assertEquals(52, pc.getLevel());
		assertFalse(pc.isInCharReset());
	}

	@Test
	public void 重置_低等級正常流程() throws Exception {
		L1PcInstance pc = enterReset(20);
		reset(pc, VALID);
		reset(pc, 2, 7);
		for (int i = 0; i < 9; i++) {
			reset(pc, 2, 0);
		}
		assertEquals(20, pc.getTempLevel());
		reset(pc, 2, 8, 0);
		assertFalse(pc.isInCharReset());
		assertEquals(20, pc.getLevel());
		assertEquals(75, total(pc));
	}

	@Test
	public void 重置_升級與點數不可超過上限() throws Exception {
		L1PcInstance pc = enterReset(52);
		reset(pc, VALID);
		for (int i = 0; i < 40; i++) {
			reset(pc, 2, 1);
		}
		assertEquals(77, total(pc));

		pc = enterReset(20);
		reset(pc, VALID);
		for (int i = 0; i < 60; i++) {
			reset(pc, 2, 0);
		}
		assertEquals(20, pc.getTempLevel());
		reset(pc, 2, 8, 1);
		assertEquals("50 級以下沒有額外點數", 75, total(pc));
	}

	@Test
	public void 重置_萬能藥點數() throws Exception {
		L1PcInstance pc = enterReset(20);
		pc.setElixirStats(2);
		reset(pc, VALID);
		reset(pc, 2, 7);
		reset(pc, 2, 8, 0);
		assertTrue("等待分配萬能藥點數", pc.isInCharReset());
		reset(pc, 3, 126, 126, 126, 126, 126, 126);
		reset(pc, 3, 23, 10, 11, 10, 11, 13); // 多 1 點
		reset(pc, 3, 25, 10, 11, 10, 8, 13); // 不可減少其他能力
		assertEquals(75, total(pc));
		reset(pc, 3, 22, 10, 11, 10, 11, 13);
		assertEquals(22, pc.getBaseStr());
		assertEquals(77, total(pc));
		assertFalse(pc.isInCharReset());
	}

	// ---- 刪除角色

	private static String deleteTime(String name) throws Exception {
		return queryString("SELECT DeleteTime FROM characters WHERE char_name='" + name + "'");
	}

	private static L1PcInstance offlinePlayer() throws Exception {
		L1PcInstance pc = player();
		L1World.getInstance().removeObject(pc);
		return pc;
	}

	@Test
	public void 刪除角色_未登入或他人角色() throws Exception {
		L1PcInstance victim = offlinePlayer();
		new C_DeleteChar(packet(victim.getName()), new Client());
		assertNull(deleteTime(victim.getName()));

		Client attacker = client(player());
		attacker.setActiveChar(null);
		new C_DeleteChar(packet(victim.getName()), attacker);
		assertNull(deleteTime(victim.getName()));
		assertEquals("0", queryString("SELECT Type FROM characters WHERE char_name='" + victim.getName() + "'"));
	}

	@Test
	public void 刪除角色_自己的角色與取消() throws Exception {
		L1PcInstance pc = offlinePlayer();
		Client client = client(pc);
		client.setActiveChar(null);
		new C_DeleteChar(packet(pc.getName()), client);
		assertNotNull("7 天後刪除", deleteTime(pc.getName()));
		new C_DeleteChar(packet(pc.getName()), client);
		assertNull("再次要求時取消", deleteTime(pc.getName()));
	}
}
