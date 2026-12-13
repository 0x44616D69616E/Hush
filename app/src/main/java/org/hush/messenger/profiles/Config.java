package org.hush.messenger.profiles;

public final class Config {
    public final int port, inboundHops, outboundHops, inboundQuantity, outboundQuantity;
    public Config(int port, int in, int out, int iq, int oq) {
        this.port = range(port, 1, 65535);
        inboundHops = range(in, 2, 8); outboundHops = range(out, 2, 8);
        inboundQuantity = range(iq, 1, 8); outboundQuantity = range(oq, 1, 8);
    }
    private static int range(int n, int min, int max) {
        if (n < min || n > max) throw new IllegalArgumentException("Value outside supported range");
        return n;
    }
    public String samOptions() {
        return "inbound.length=" + inboundHops + " outbound.length=" + outboundHops +
               " inbound.quantity=" + inboundQuantity + " outbound.quantity=" + outboundQuantity;
    }
}
