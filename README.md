# caddy-custom-domains

Reference code for letting customers put **their own domains** on your SaaS (`shop.their-company.com` instead of `their-company.your-app.com`), with **automatic HTTPS** from [Caddy](https://caddyserver.com)'s on-demand TLS and a Spring Boot app that decides which hostnames are allowed.

It's the skeleton of how custom domains work at [PresenceWave](https://presencewave.com), rewritten without anything product-specific. The write-up behind it is on the [PresenceWave blog](https://blog.presencewave.com).

It's a starting point to read and adapt, not a library: swap the in-memory store for your database and the demo account header for your login.

## How it works

```mermaid
flowchart LR
    Visitor -- "https://shop.acme.com" --> DNS["Customer's DNS<br/>shop CNAME proxy.example.com"]
    DNS --> Caddy["Caddy on proxy.example.com<br/>on-demand TLS"]
    Caddy -- "1. new hostname? GET /allow-domain" --> App
    Caddy -- "2. certificate" --> LE["Let's Encrypt"]
    Caddy -- "3. Host: app.example.com<br/>X-Original-Host: shop.acme.com" --> App["Your app<br/>app.example.com"]
    App --> Filter["HostResolutionFilter<br/>platform host or customer site?"]
```

1. **The customer adds a domain** in your dashboard (`acme.com`) and gets two DNS records to create:
   - `TXT _domain-verify.acme.com` = a random token, which proves they own the domain;
   - `CNAME shop.acme.com` → `proxy.example.com`, which sends visitors to Caddy.
2. **They click Verify.** The app looks up the TXT record. Only the account whose token is in DNS can verify, and only if nobody verified the domain first.
3. **The first visitor arrives.** Caddy has no certificate for `shop.acme.com`, so during the TLS handshake it asks the app `GET /allow-domain?domain=shop.acme.com`. A 200 means go ahead: Caddy gets a certificate from Let's Encrypt in a couple of seconds and keeps it (and renews it) from then on. Anything else means no certificate.
4. **Caddy forwards the request** to the app under the app's own hostname, with the visitor's hostname in `X-Original-Host`. The app's filter looks that hostname up and renders the customer's site, or answers 404.
5. **Every day** a job re-checks each verified domain's TXT record. Three misses in a row unverify it, which stops both new certificates and requests.

Your app doesn't move. It keeps its own hostname, load balancer and certificate; Caddy is a small extra server in front, only for customer domains.

## What's in here

| Path | What it does |
|---|---|
| `caddy/Caddyfile` | The production config: on-demand TLS with an `ask` endpoint, HTTP→HTTPS, and the reverse proxy with `X-Original-Host`. |
| `tls/AllowDomainController` | The `ask` endpoint. 200 for platform hosts and live customer sites, 403 for everything else, 500 (still a refusal) if the check breaks. Has a **report-only** mode for rolling it out safely. |
| `domain/DomainService` | All the rules in one place: adding and verifying domains, adding sites, the certificate decision, resolving a request's site, and the re-check. |
| `routing/HostResolutionFilter` | Sends platform hosts to your normal controllers and customer hostnames to `SiteController`; unknown hosts get 404, never your dashboard. |
| `dns/` | Hostname normalising (URLs, ports, upper case, IDNs) and DNS lookups through the JDK, with no extra dependency. `LocalDnsLookup` says yes to everything for local runs. |
| `jobs/DomainRecheckJob` | The daily re-check, in small batches, with `OFF`, `DRY_RUN` and `ON` modes. |
| `web/DomainController` | The dashboard API: add a domain, see its DNS records, verify, add sites. |

## Run the tests

Requirements: **JDK 21**. The Gradle wrapper downloads Gradle.

```bash
./gradlew test
```

The tests need no DNS, no database and no Caddy: `TestSupport` wires the service to an in-memory store and a fake DNS.

## Try it locally with Caddy

Requirements: Docker. This runs Caddy with its own local certificate authority instead of Let's Encrypt, and the app with fake DNS.

```bash
./gradlew bootJar && docker compose up --build -d

api() { curl -s -H 'Host: app.localhost' -H 'Content-Type: application/json' "$@"; }

# Add and verify a domain, then put a site on a hostname under it
ID=$(api -d '{"hostname":"acme.test"}' localhost:8080/api/domains | jq -r .id)
api -X POST localhost:8080/api/domains/$ID/verify
api -d '{"hostname":"shop.acme.test","title":"Acme Shop"}' localhost:8080/api/domains/$ID/sites

# Visit it through Caddy: the certificate is issued during this first request
curl -k --resolve shop.acme.test:8443:127.0.0.1 https://shop.acme.test:8443/products/1

# A hostname without a site gets no certificate at all (curl: TLS alert)
curl -k --resolve other.acme.test:8443:127.0.0.1 https://other.acme.test:8443/
docker compose logs app | grep ALLOW_DOMAIN
```

## Going to production

1. **A server for Caddy** with a public IP. Ports 80 and 443 open. A small VM is plenty: Caddy is written in Go and does very little per request.
2. **DNS:** an `A` record `proxy.example.com` → that IP. That's the hostname every customer CNAMEs to, so it should never change. If you ever move servers, update this one record.
3. **Install Caddy** ([packages](https://caddyserver.com/docs/install)), copy `caddy/Caddyfile` to `/etc/caddy/Caddyfile` with your hostnames, then `caddy validate --config /etc/caddy/Caddyfile` and `systemctl reload caddy`.
4. **Keep Caddy's data directory** (`/var/lib/caddy` with the packages). That's where certificates live; losing it means re-issuing everything and hitting rate limits.
5. **In the app:** set `PLATFORM_HOSTS`, `CNAME_TARGET`, and leave `ALLOW_DOMAIN_ENFORCE=false` at first. Watch the logs for `ALLOW_DOMAIN would-deny`: any real customer hostname there means a rule is wrong. Once it's only junk, set it to `true`.
6. **Monitor the proxy from outside.** If Caddy is down, every customer site is down while your app looks healthy.

## Things that bite

- **Customers can't CNAME an apex domain** (`acme.com` itself) at most DNS providers. This design puts sites on subdomains (`shop.`, `www.`, `blog.`). If you need apexes, give customers an `A` record to the proxy's IP, and accept that the IP can then never change.
- **Cloudflare's orange cloud** (proxied record) in front of a customer's CNAME puts a second proxy and certificate in the way, and settings like "Always Use HTTPS" can break Let's Encrypt's HTTP challenge. Ask customers to use "DNS only" for the record.
- **`/allow-domain` must answer whatever `Host` it's called with.** Caddy may reach the app by an internal name. The filter lets the path through for any host; we found this out when the local setup refused every certificate.
- **The `ask` endpoint is public and its input is hostile.** Normalise the hostname, sanitise it before logging, and keep it fast: Caddy calls it during a TLS handshake.
- **`X-Original-Host` can be forged** by anyone who reaches the app directly. The app applies every rule again, so the worst case is a verified customer's public site shown under the app's hostname. If customer hostnames serve anything private, set `PROXY_SECRET` on both sides.
- **Never unverify a domain on a failed DNS lookup**, only on a confirmed missing record, several times in a row. Otherwise one bad resolver night takes customer sites down.

## License

MIT
