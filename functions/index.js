
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const crypto = require("crypto");

admin.initializeApp();

const db = admin.firestore();

const hashCode = (code) =>
  crypto.createHash("sha256").update(code).digest("hex");

function requireAdmin(request) {
  if (!request.auth || request.auth.token.admin !== true) {
    throw new HttpsError("permission-denied", "Admin only");
  }
}

// تفعيل رمز الدخول وربطه بأول مستخدم
exports.activateCode = onCall(
  { region: "europe-west1" },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Login required");
    }

    if (request.auth.token.firebase?.sign_in_provider !== "anonymous") {
      throw new HttpsError("permission-denied", "Anonymous login required");
    }

    const code = String(request.data?.code || "").trim().toUpperCase();

    if (!/^[A-F0-9]{24}$/.test(code)) {
      throw new HttpsError("invalid-argument", "Invalid code");
    }

    const ref = db.collection("accessCodes").doc(hashCode(code));

    return db.runTransaction(async (tx) => {
      const snap = await tx.get(ref);

      if (!snap.exists) {
        throw new HttpsError("not-found", "Code not found");
      }

      const data = snap.data();

      if (data.active !== true) {
        throw new HttpsError("permission-denied", "Code disabled");
      }

      if (data.expiresAt && data.expiresAt.toMillis() < Date.now()) {
        throw new HttpsError("deadline-exceeded", "Code expired");
      }

      if (data.uid && data.uid !== request.auth.uid) {
        throw new HttpsError("permission-denied", "Code already used");
      }

      if (!data.uid) {
        tx.update(ref, {
          uid: request.auth.uid,
          activatedAt: admin.firestore.FieldValue.serverTimestamp()
        });
      }

      return { success: true };
    });
  }
);

// إنشاء رمز جديد للأدمن
exports.createAccessCode = onCall(
  { region: "europe-west1" },
  async (request) => {
    requireAdmin(request);

    const code = crypto.randomBytes(12).toString("hex").toUpperCase();

    await db.collection("accessCodes").doc(hashCode(code)).set({
      active: true,
      uid: null,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      expiresAt: null
    });

    return { code };
  }
);

// إيقاف أو إعادة تفعيل رمز
exports.setCodeStatus = onCall(
  { region: "europe-west1" },
  async (request) => {
    requireAdmin(request);

    const code = String(request.data?.code || "").trim().toUpperCase();
    const active = request.data?.active;

    if (!/^[A-F0-9]{24}$/.test(code) || typeof active !== "boolean") {
      throw new HttpsError("invalid-argument", "Invalid input");
    }

    const ref = db.collection("accessCodes").doc(hashCode(code));
    const snap = await ref.get();

    if (!snap.exists) {
      throw new HttpsError("not-found", "Code not found");
    }

    await ref.update({ active });

    return { success: true };
  }
);
