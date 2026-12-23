package l1j.server.server;

import java.io.UnsupportedEncodingException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.xml.bind.DatatypeConverter;

/**
 * 密碼雜湊
 * <p>
 * 新格式: P1$salt$hash (PBKDF2-HmacSHA1, 每個帳號各自的 salt), 共 48 個字元, 可存入原本的 accounts.password 欄位。<br>
 * 舊格式: Base64(SHA1(密碼)), 仍可驗證, 登入成功後由 Account 轉換成新格式。
 */
public final class PasswordHash {
	private static final String PREFIX = "P1$";

	private static final int ITERATIONS = 100000;

	private static final int SALT_BYTES = 12;

	private static final int HASH_BITS = 160;

	private static final SecureRandom _random = new SecureRandom();

	private PasswordHash() {
	}

	public static String create(String password) throws GeneralSecurityException {
		byte[] salt = new byte[SALT_BYTES];
		_random.nextBytes(salt);
		return PREFIX + DatatypeConverter.printBase64Binary(salt) + "$"
				+ DatatypeConverter.printBase64Binary(pbkdf2(password, salt));
	}

	public static boolean isLegacy(String stored) {
		return !stored.startsWith(PREFIX);
	}

	public static boolean verify(String password, String stored) throws GeneralSecurityException, UnsupportedEncodingException {
		if ((password == null) || (stored == null)) {
			return false;
		}
		byte[] expected;
		byte[] actual;
		if (isLegacy(stored)) {
			expected = DatatypeConverter.parseBase64Binary(stored);
			actual = MessageDigest.getInstance("SHA").digest(password.getBytes("UTF-8"));
		} else {
			String[] parts = stored.split("\\$");
			if (parts.length != 3) {
				return false;
			}
			expected = DatatypeConverter.parseBase64Binary(parts[2]);
			actual = pbkdf2(password, DatatypeConverter.parseBase64Binary(parts[1]));
		}
		return MessageDigest.isEqual(expected, actual);
	}

	private static byte[] pbkdf2(String password, byte[] salt) throws GeneralSecurityException {
		PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, HASH_BITS);
		return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
	}
}
