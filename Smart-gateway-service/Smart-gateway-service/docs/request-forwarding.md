# Smart Gateway request forwarding

The gateway uses the matched route's `targetBaseUrl` as the backend origin and preserves any path already present in that URL. It then appends the optional `targetPathPrefix` and the complete incoming request path, joining only at slash boundaries. The raw incoming query string is appended unchanged. For example, base URL `https://backend.example/base/`, prefix `/v1/`, and incoming path `/api/users` produce `https://backend.example/base/v1/api/users`.

The gateway forwards the HTTP method and request body. It filters hop-by-hop headers, headers named by the `Connection` header, and sensitive authentication/cookie headers from requests and responses. Configured ADD/REMOVE header rules are applied in execution order to the outbound request; unsafe headers are removed after the rules are applied.

Each outbound backend request uses the route's `responseTimeoutMs` for connection and response-read timeouts. Backend timeouts map to 504, connection failures to 502, and unexpected gateway errors return a sanitized 500 response.
