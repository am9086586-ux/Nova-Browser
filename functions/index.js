const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const crypto = require("crypto");

admin.initializeApp();

const db = admin.firestore();
const REGION = "europe-west1";

const hashCode = (code) =>
  crypto.createHash("sha256").update(code).digest("hex");

function requireAdmin(request) {
  if (!request.auth || request.auth.token.admin !== true) {
    throw new HttpsError("permission-denied", "Admin only");
  }
}

// =====================================================
// حالة التطبيق والصيانة
// =====================================================

exports.getAppStatus = onCall(
  { region: REGION },
  async () => {
    const snap = await db.collection("settings").doc("app").get();
    const data = snap.exists ? snap.data() : {};

    return {
      maintenanceEnabled: data.maintenanceEnabled === true,
      maintenanceMessage:
        data.maintenanceMessage || "التطبيق تحت الصيانة، حاول لاحقاً."
    };
  }
);

// تشغيل أو إيقاف الصيانة — للأدمن فقط
exports.setMaintenanceMode = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const enabled = request.data?.enabled;
    const message = String(
      request.data?.message || "التطبيق تحت الصيانة، حاول لاحقاً."
    ).trim().slice(0, 300);

    if (typeof enabled !== "boolean") {
      throw new HttpsError("invalid-argument", "Invalid maintenance status");
    }

    await db.collection("settings").doc("app").set(
      {
        maintenanceEnabled: enabled,
        maintenanceMessage: message,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        updatedBy: request.auth.uid
      },
      { merge: true }
    );

    return { success: true };
  }
);

// =====================================================
// تفعيل الرمز وربطه بأول جهاز
// =====================================================

exports.activateCode = onCall(
  { region: REGION },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Login required");
    }

    if (
      request.auth.token.firebase?.sign_in_provider !== "anonymous"
    ) {
      throw new HttpsError(
        "permission-denied",
        "Anonymous login required"
      );
    }

    const code = String(request.data?.code || "")
      .trim()
      .toUpperCase();

    if (!/^[A-F0-9]{24}$/.test(code)) {
      throw new HttpsError("invalid-argument", "Invalid code");
    }

    const deviceName = String(
      request.data?.deviceName || "جهاز غير معروف"
    ).trim().slice(0, 100);

    const codeRef = db
      .collection("accessCodes")
      .doc(hashCode(code));

    const settingsRef = db
      .collection("settings")
      .doc("app");

    return db.runTransaction(async (tx) => {
      // قراءة حالة الصيانة
      const settingsSnap = await tx.get(settingsRef);
      const settings = settingsSnap.exists
        ? settingsSnap.data()
        : {};

      if (settings.maintenanceEnabled === true) {
        throw new HttpsError(
          "unavailable",
          settings.maintenanceMessage ||
            "التطبيق تحت الصيانة حالياً."
        );
      }

      // قراءة الرمز
      const codeSnap = await tx.get(codeRef);

      if (!codeSnap.exists) {
        throw new HttpsError("not-found", "Code not found");
      }

      const data = codeSnap.data();

      if (data.active !== true) {
        throw new HttpsError(
          "permission-denied",
          "Code disabled"
        );
      }

      if (
        data.expiresAt &&
        typeof data.expiresAt.toMillis === "function" &&
        data.expiresAt.toMillis() < Date.now()
      ) {
        throw new HttpsError(
          "deadline-exceeded",
          "Code expired"
        );
      }

      const uid = request.auth.uid;

      // منع استخدام الرمز من جهاز آخر
      if (data.uid && data.uid !== uid) {
        throw new HttpsError(
          "permission-denied",
          "Code already used on another device"
        );
      }

      // ربط الرمز بأول جهاز يستخدمه
      if (!data.uid) {
        tx.update(codeRef, {
          uid: uid,
          activatedAt:
            admin.firestore.FieldValue.serverTimestamp()
        });
      }

      // سجل مستقل لكل عملية دخول
      const loginRef = codeRef
        .collection("loginLogs")
        .doc();

      tx.set(loginRef, {
        uid: uid,
        deviceName: deviceName,
        personName: data.personName || "ضيف NOVA",
        loggedAt:
          admin.firestore.FieldValue.serverTimestamp()
      });

      return {
        success: true,
        personName: data.personName || "ضيف NOVA"
      };
    });
  }
);

// =====================================================
// إنشاء رمز جديد للأدمن
// =====================================================

exports.createAccessCode = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const code = crypto
      .randomBytes(12)
      .toString("hex")
      .toUpperCase();

    await db
      .collection("accessCodes")
      .doc(hashCode(code))
      .set({
        active: true,
        uid: null,
        createdAt:
          admin.firestore.FieldValue.serverTimestamp(),
        expiresAt: null
      });

    return { code };
  }
);

// =====================================================
// إيقاف أو إعادة تفعيل رمز
// =====================================================

exports.setCodeStatus = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const code = String(request.data?.code || "")
      .trim()
      .toUpperCase();

    const active = request.data?.active;

    if (
      !/^[A-F0-9]{24}$/.test(code) ||
      typeof active !== "boolean"
    ) {
      throw new HttpsError("invalid-argument", "Invalid input");
    }

    const ref = db
      .collection("accessCodes")
      .doc(hashCode(code));

    const snap = await ref.get();

    if (!snap.exists) {
      throw new HttpsError("not-found", "Code not found");
    }

    await ref.update({
      active: active,
      updatedAt:
        admin.firestore.FieldValue.serverTimestamp()
    });

    return { success: true };
  }
);
