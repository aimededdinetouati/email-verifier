package com.example.emailverifier.dns;

import org.xbill.DNS.*;
import org.xbill.DNS.Record;

import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public class DnsResolver {
    private final int timeoutMs;

    public DnsResolver(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public List<String> resolveMailServers(String domain) throws DnsException {
        try {
            ExtendedResolver resolver = new ExtendedResolver();
            resolver.setTimeout(Duration.ofMillis(timeoutMs));

            // 1. Look up MX records
            Lookup mxLookup = new Lookup(domain, Type.MX);
            mxLookup.setResolver(resolver);
            Record[] mxRecords = mxLookup.run();

            int mxResult = mxLookup.getResult();
            if (mxResult == Lookup.SUCCESSFUL && mxRecords != null) {
                return Arrays.stream(mxRecords)
                        .filter(MXRecord.class::isInstance)
                        .map(MXRecord.class::cast)
                        .sorted(Comparator.comparingInt(MXRecord::getPriority))
                        .map(mx -> stripTrailingDot(mx.getTarget().toString()))
                        .toList();
            }

            // 2. If no MX records found, fall back to A/AAAA records (implicit MX)
            if (mxResult == Lookup.TYPE_NOT_FOUND) {
                if (hasRecord(domain, resolver, Type.A) || hasRecord(domain, resolver, Type.AAAA)) {
                    return List.of(stripTrailingDot(domain));
                }
                throw new DnsException(DnsException.ErrorType.NO_MAIL_CAPABILITY, "Domain has no mail capability (no MX or address records)");
            }

            if (mxResult == Lookup.HOST_NOT_FOUND) {
                throw new DnsException(DnsException.ErrorType.NO_MAIL_CAPABILITY, "Domain does not exist (NXDOMAIN)");
            }

            if (mxResult == Lookup.TRY_AGAIN) {
                throw new DnsException(DnsException.ErrorType.TIMEOUT, "DNS lookup timed out or temporary failure");
            }

            throw new DnsException(DnsException.ErrorType.OTHER, "DNS lookup failed: " + mxLookup.getErrorString());

        } catch (TextParseException e) {
            throw new DnsException(DnsException.ErrorType.NO_MAIL_CAPABILITY, "Invalid domain format: " + e.getMessage());
        } catch (Exception e) {
            if (e instanceof DnsException) {
                throw (DnsException) e;
            }
            throw new DnsException(DnsException.ErrorType.OTHER, "Unexpected DNS resolution error", e);
        }
    }

    private boolean hasRecord(String domain, Resolver resolver, int type) throws TextParseException {
        Lookup lookup = new Lookup(domain, type);
        lookup.setResolver(resolver);
        Record[] records = lookup.run();
        return lookup.getResult() == Lookup.SUCCESSFUL && records != null && records.length > 0;
    }

    private String stripTrailingDot(String hostname) {
        if (hostname == null) {
            return null;
        }
        if (hostname.endsWith(".")) {
            return hostname.substring(0, hostname.length() - 1);
        }
        return hostname;
    }
}
