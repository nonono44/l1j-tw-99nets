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
package l1j.server.telnet;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;

public class TelnetServer {
	private static Logger _log = Logger.getLogger(TelnetServer.class.getName());

	private static TelnetServer _instance;

	private class ServerThread extends Thread {
		private final ServerSocket _sock;

		ServerThread(ServerSocket sock) {
			_sock = sock;
		}

		@Override
		public void run() {
			try {
				while (true) {
					Socket sock = _sock.accept();
					new TelnetConnection(sock);
				}
			} catch (IOException e) {
			}
			try {
				_sock.close();
			} catch (IOException e) {
			}
		}
	}

	private TelnetServer() {
	}

	/**
	 * @return 使用中的 port, 沒有啟動時為 -1
	 */
	public int start() {
		try {
			InetAddress address = InetAddress.getByName(Config.TELNET_BIND_ADDRESS);
			if (!address.isLoopbackAddress() && Config.TELNET_PASSWORD.isEmpty()) {
				_log.severe("TelnetBindAddress 不是本機位址, 必須設定 TelnetPassword, Telnet 沒有啟動。");
				System.out.println("Telnet 沒有啟動: 請設定 TelnetPassword");
				return -1;
			}
			ServerSocket sock = new ServerSocket(Config.TELNET_SERVER_PORT, 50, address);
			new ServerThread(sock).start();
			return sock.getLocalPort();
		} catch (IOException e) {
			_log.log(Level.SEVERE, "Telnet 啟動失敗", e);
			System.out.println("Telnet 啟動失敗: " + e.getMessage());
			return -1;
		}
	}

	public static TelnetServer getInstance() {
		if (_instance == null) {
			_instance = new TelnetServer();
		}
		return _instance;
	}
}
