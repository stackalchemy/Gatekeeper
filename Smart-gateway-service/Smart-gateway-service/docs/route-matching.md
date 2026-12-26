# Smart Gateway route matching

The Management Service currently stores and returns `pathPattern` as a string. Its write validation requires a leading slash, rejects whitespace, and limits the value to 255 characters, but it does not define path-variable or wildcard syntax. The Smart Gateway therefore treats supported patterns as exact path strings. It does not assign meaning to `{name}`, `*`, or `**`.

Matching compares the incoming request path exactly, without query or fragment components. HTTP methods compare case-insensitively. Inactive routes and unsupported patterns are ignored.

When multiple active routes use the same exact path, the matcher first selects a route that allows the incoming method. If more than one route allows it, the route with the lexicographically smallest `routeId` wins. If none allows it, the result is `METHOD_NOT_ALLOWED` and the result includes the sorted union of configured methods from those exact-path routes. No path match returns `NOT_FOUND`.

Adding path variables or wildcard matching requires an explicit Management Service path-pattern contract before implementation.
