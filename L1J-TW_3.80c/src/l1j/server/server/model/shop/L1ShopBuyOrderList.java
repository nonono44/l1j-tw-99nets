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
package l1j.server.server.model.shop;

import java.util.List;

import l1j.server.Config;
import l1j.server.server.model.L1TaxCalculator;
import l1j.server.server.templates.L1ShopItem;
import l1j.server.server.utils.collections.Lists;

class L1ShopBuyOrder {
	private final L1ShopItem _item;

	private final int _count;

	public L1ShopBuyOrder(L1ShopItem item, int count) {
		_item = item;
		_count = count;
	}

	public L1ShopItem getItem() {
		return _item;
	}

	public int getCount() {
		return _count;
	}
}

public class L1ShopBuyOrderList {
	private final L1Shop _shop;

	private final List<L1ShopBuyOrder> _list = Lists.newList();

	private final L1TaxCalculator _taxCalc;

	/** 一次交易的總額與單一道具數量上限 */
	private static final long MAX_AMOUNT = 2000000000L;

	/** 不可堆疊的道具, 一次最多購買的數量(背包上限) */
	private static final long MAX_UNSTACKABLE = 180;

	private long _totalWeight = 0;

	private long _totalPrice = 0;

	private long _totalPriceTaxIncluded = 0;

	/** 訂單內含有不正常的數量或編號時為 false, 整筆訂單不成立 */
	private boolean _valid = true;

	L1ShopBuyOrderList(L1Shop shop) {
		_shop = shop;
		_taxCalc = new L1TaxCalculator(shop.getNpcId());
	}

	public void add(int orderNumber, int count) {
		if (!_valid) {
			return;
		}
		if ((orderNumber < 0) || (orderNumber >= _shop.getSellingItems().size()) || (count <= 0)) {
			_valid = false;
			return;
		}
		L1ShopItem shopItem = _shop.getSellingItems().get(orderNumber);

		int price = (int) (shopItem.getPrice() * Config.RATE_SHOP_SELLING_PRICE);
		long amount = (long) count * shopItem.getPackCount();
		if ((price < 0) || (amount <= 0) || (amount > MAX_AMOUNT)) {
			_valid = false;
			return;
		}
		// 以 long 計算, 避免溢位
		_totalPrice += (long) price * count;
		_totalPriceTaxIncluded += _taxCalc.layTax(price) * count;
		_totalWeight += (long) shopItem.getItem().getWeight() * amount;
		if ((_totalPrice > MAX_AMOUNT) || (_totalPriceTaxIncluded > MAX_AMOUNT)) {
			_valid = false;
			return;
		}

		if (shopItem.getItem().isStackable()) {
			_list.add(new L1ShopBuyOrder(shopItem, (int) amount));
			return;
		}

		if (_list.size() + amount > MAX_UNSTACKABLE) {
			_valid = false;
			return;
		}
		for (int i = 0; i < amount; i++) {
			_list.add(new L1ShopBuyOrder(shopItem, 1));
		}
	}

	/**
	 * @return 訂單內容(編號、數量、總額)都正常時為 true
	 */
	public boolean isValid() {
		return _valid;
	}

	List<L1ShopBuyOrder> getList() {
		return _list;
	}

	public long getTotalWeight() {
		return _totalWeight;
	}

	public int getTotalPrice() {
		return (int) _totalPrice; // isValid() 時不會超過上限
	}

	public int getTotalPriceTaxIncluded() {
		return (int) _totalPriceTaxIncluded; // isValid() 時不會超過上限
	}

	L1TaxCalculator getTaxCalculator() {
		return _taxCalc;
	}
}
