package pe.cid.sgai.seguridad.domain;

public enum AlgoritmoTotp {
    SHA1("HmacSHA1", 20),
    SHA256("HmacSHA256", 32);

    private final String mac;
    private final int bytes;

    AlgoritmoTotp(String mac, int bytes) {
        this.mac = mac;
        this.bytes = bytes;
    }

    public String mac() { return mac; }
    public int bytes() { return bytes; }
}
