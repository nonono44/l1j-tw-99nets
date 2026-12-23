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
package l1j.server.server.storage.mysql;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.TimerTask;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.GZIPOutputStream;

import l1j.server.Config;
import l1j.server.L1Message;

/**
 * MySQL dump 備份程序
 * <p>
 * 直接執行 mysqldump 並由程式寫檔與壓縮, 不經過 shell, 各作業系統行為相同。
 * 
 * @author L1J-TW-99nets
 */
public class MysqlAutoBackup extends TimerTask {
	private static Logger _log = Logger.getLogger(MysqlAutoBackup.class.getName());

	private static MysqlAutoBackup _instance;

	private static final File dir = new File("DbBackup");

	public static MysqlAutoBackup getInstance() {
		if (_instance == null) {
			_instance = new MysqlAutoBackup();
		}
		return _instance;
	}

	public MysqlAutoBackup() {
		L1Message.getInstance();
	}

	@Override
	public void run() {
		System.out.println("(MYSQL is backing now...)");
		try {
			backup();
			System.out.println("(MYSQL is backed over.)" + "\n" + L1Message.waitingforuser);// 等待玩家連線
		} catch (Exception e) {
			_log.log(Level.SEVERE, "MySQL 備份失敗", e);
			System.out.println("(MYSQL backup FAILED: " + e.getMessage() + ")");
		}
	}

	/**
	 * @return 備份檔
	 */
	File backup() throws Exception {
		dir.mkdirs();
		File file = new File(dir, new SimpleDateFormat("yyyy-MM-dd-kkmm").format(new Date())
				+ (Config.CompressGzip ? ".sql.gz" : ".sql"));

		ProcessBuilder builder = new ProcessBuilder(getCommand());
		builder.environment().put("MYSQL_PWD", Config.DB_PASSWORD); // 密碼不出現在指令列
		File errorLog = File.createTempFile("mysqldump", ".log");
		builder.redirectError(errorLog);
		boolean isSuccess = false;
		try {
			Process process = builder.start();
			process.getOutputStream().close();
			InputStream in = process.getInputStream();
			OutputStream out = new FileOutputStream(file);
			try {
				if (Config.CompressGzip) {
					out = new GZIPOutputStream(out);
				}
				byte[] buffer = new byte[8192];
				int size;
				while ((size = in.read(buffer)) != -1) {
					out.write(buffer, 0, size);
				}
			} finally {
				out.close();
				in.close();
			}
			int exitCode = process.waitFor();
			if (exitCode != 0) {
				throw new Exception("mysqldump exit code " + exitCode + ": "
						+ new String(java.nio.file.Files.readAllBytes(errorLog.toPath())).trim());
			}
			isSuccess = true;
			return file;
		} finally {
			errorLog.delete();
			if (!isSuccess) { // 不留下不完整的備份檔
				file.delete();
			}
		}
	}

	private static List<String> getCommand() {
		// jdbc:mysql://host:port/database?options
		URI uri = URI.create(Config.DB_URL.substring("jdbc:".length()));
		List<String> command = new ArrayList<String>();
		command.add("mysqldump");
		command.add("--user=" + Config.DB_LOGIN);
		if (uri.getHost() != null) {
			command.add("--host=" + uri.getHost());
		}
		if (uri.getPort() != -1) {
			command.add("--port=" + uri.getPort());
		}
		command.add("--opt");
		command.add("--skip-extended-insert");
		command.add("--skip-quick");
		command.add(uri.getPath().substring(1));
		return command;
	}
}
