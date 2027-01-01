package tg;
import java.math.BigInteger;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** Find Hub rotating ID (secp160r1, 20 bytes). */
final class Eid {
    static final BigInteger P = new BigInteger("ffffffffffffffffffffffffffffffff7fffffff", 16),
        N = new BigInteger("0100000000000000000001f4c8f927aed3ca752257", 16),
        GX = new BigInteger("4a96b5688ef573284664698968c38bb913cbfc82", 16),
        GY = new BigInteger("23a628553168947d59dcc912042351377ac5fb32", 16),
        THREE = BigInteger.valueOf(3);

    static String of(byte[] key, long counter) {
        try {
            int t = (int) (counter & ~1023L);
            byte[] b = new byte[32];
            for (int i = 0; i < 11; i++) b[i] = (byte) 0xff;
            b[11] = b[27] = 10;
            for (int i = 0; i < 4; i++) b[12 + i] = b[28 + i] = (byte) (t >>> (24 - 8 * i));
            Cipher c = Cipher.getInstance("AES/ECB/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
            return hex(x(new BigInteger(1, c.doFinal(b)).mod(N)), 40);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    static String hex(BigInteger v, int len) {
        StringBuilder s = new StringBuilder(v.toString(16));
        while (s.length() < len) s.insert(0, '0');
        return s.toString();
    }

    private static BigInteger mul(BigInteger a, BigInteger b) { return a.multiply(b).mod(P); }

    /** x coordinate of k*G, using Jacobian coordinates. */
    private static BigInteger x(BigInteger k) {
        BigInteger X = BigInteger.ONE, Y = BigInteger.ONE, Z = BigInteger.ZERO;
        for (int i = k.bitLength() - 1; i >= 0; i--) {
            if (Z.signum() != 0) { // double (a = -3)
                BigInteger d = mul(Z, Z), g = mul(Y, Y), bt = mul(X, g);
                BigInteger al = mul(THREE, mul(X.subtract(d), X.add(d)));
                BigInteger x3 = mul(al, al).subtract(bt.shiftLeft(3)).mod(P);
                Z = mul(Y, Z).shiftLeft(1).mod(P);
                Y = mul(al, bt.shiftLeft(2).subtract(x3)).subtract(mul(g, g).shiftLeft(3)).mod(P);
                X = x3;
            }
            if (k.testBit(i)) { // add G
                if (Z.signum() == 0) { X = GX; Y = GY; Z = BigInteger.ONE; continue; }
                BigInteger zz = mul(Z, Z), h = mul(GX, zz).subtract(X).mod(P);
                BigInteger r = mul(GY, mul(zz, Z)).subtract(Y).mod(P);
                BigInteger hh = mul(h, h), hhh = mul(h, hh), v = mul(X, hh);
                BigInteger x3 = mul(r, r).subtract(hhh).subtract(v.shiftLeft(1)).mod(P);
                Y = mul(r, v.subtract(x3)).subtract(mul(Y, hhh)).mod(P);
                Z = mul(Z, h);
                X = x3;
            }
        }
        BigInteger zi = Z.modInverse(P);
        return mul(X, mul(zi, zi));
    }
}
