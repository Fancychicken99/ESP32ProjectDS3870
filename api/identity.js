import { timingSafeEqual } from "node:crypto";
import { createRemoteJWKSet, jwtVerify } from "jose";

function httpsUrl(value, name) {
  const url = new URL(value);
  if (url.protocol !== "https:" || url.username || url.password || url.hash) {
    throw new Error(`${name} must be an HTTPS URL without credentials or a fragment.`);
  }
  return url;
}

export function createReaderResolver(pool, env = process.env, verificationKey) {
  const mode = env.AUTH_MODE ?? "development";
  if (mode === "development") {
    const { DEV_TOKEN, DEV_READER_ID } = env;
    if (env.NODE_ENV === "production" || !DEV_TOKEN || DEV_TOKEN.length < 32 ||
        !/^[1-9][0-9]*$/.test(DEV_READER_ID ?? "")) {
      throw new Error("Development auth requires DEV_TOKEN and DEV_READER_ID and is unavailable in production.");
    }
    const expected = Buffer.from(`Bearer ${DEV_TOKEN}`);
    return async (header) => {
      const supplied = Buffer.from(header ?? "");
      return supplied.length === expected.length && timingSafeEqual(supplied, expected)
        ? { readerId: DEV_READER_ID } : { status: 401 };
    };
  }

  if (mode !== "oidc") throw new Error("AUTH_MODE must be development or oidc.");
  const { OIDC_ISSUER, OIDC_AUDIENCE, OIDC_JWKS_URL } = env;
  if (!OIDC_ISSUER || !OIDC_AUDIENCE || !OIDC_JWKS_URL || Buffer.byteLength(OIDC_ISSUER) > 512) {
    throw new Error("OIDC auth requires OIDC_ISSUER, OIDC_AUDIENCE, and OIDC_JWKS_URL.");
  }
  httpsUrl(OIDC_ISSUER, "OIDC_ISSUER");
  const jwksUrl = httpsUrl(OIDC_JWKS_URL, "OIDC_JWKS_URL");
  const keys = verificationKey ?? createRemoteJWKSet(jwksUrl);

  return async (header) => {
    const token = /^Bearer ([^\s]+)$/i.exec(header ?? "")?.[1];
    if (!token) return { status: 401 };
    let claims;
    try {
      ({ payload: claims } = await jwtVerify(token, keys, {
        issuer: OIDC_ISSUER,
        audience: OIDC_AUDIENCE,
        algorithms: ["RS256"],
        requiredClaims: ["exp", "sub"],
      }));
    } catch {
      return { status: 401 };
    }
    if (typeof claims.sub !== "string" || !claims.sub || Buffer.byteLength(claims.sub) > 255) {
      return { status: 401 };
    }

    const [identity] = await pool.query(
      "SELECT reader_id FROM reader_identities WHERE issuer = ? AND subject = ?",
      [Buffer.from(OIDC_ISSUER), Buffer.from(claims.sub)],
    );
    if (identity) return { readerId: String(identity.reader_id) };
    if (env.OIDC_AUTO_PROVISION !== "true") return { status: 403 };
    const connection = await pool.getConnection();
    try {
      await connection.beginTransaction();
      const reader = await connection.query("INSERT INTO readers () VALUES ()");
      await connection.query(
        "INSERT INTO reader_identities (issuer, subject, reader_id) VALUES (?, ?, ?)",
        [Buffer.from(OIDC_ISSUER), Buffer.from(claims.sub), reader.insertId],
      );
      await connection.commit();
      return { readerId: String(reader.insertId) };
    } catch (error) {
      await connection.rollback();
      if (error.code !== "ER_DUP_ENTRY") throw error;
    } finally {
      await connection.release();
    }
    const [created] = await pool.query(
      "SELECT reader_id FROM reader_identities WHERE issuer = ? AND subject = ?",
      [Buffer.from(OIDC_ISSUER), Buffer.from(claims.sub)],
    );
    return created ? { readerId: String(created.reader_id) } : { status: 403 };
  };
}
