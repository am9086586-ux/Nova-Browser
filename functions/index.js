
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const crypto = require("crypto");

admin.initializeApp();

const db = admin.firestore();
const REGION = "europe-west1";
const ADMIN_EMAIL = "am9086586@gmail.com";

const APP_SETTINGS_REF = db.collection("settings").doc("app");
const ACCESS_CODES = db.collection("accessCodes");

const DEFAULT_MAINTENANCE_MESSAGE =
  "التطبيق تحت الصيانة، حاول لاحقاً.";

const DEFAULT_UPDATE_MESSAGE =
  "يرجى تحديث التطبيق للمتابعة.";

const serverTime = () =>
  admin.firestore.FieldValue.serverTimestamp();

const hashCode = (code) =>
  crypto.createHash("sha256").update(code).digest("hex");

// =====================================================
// ADMIN AUTHORIZATION
// =====================================================

function requireAdmin(request) {
  const user = request.auth;

  if (
    !user ||
    String(user.token.email || "").toLowerCase() !== ADMIN_EMAIL ||
    user.token.email_verified !== true
  ) {
    throw new HttpsError(
      "permission-denied",
      "هذا الحساب غير مصرح له بإدارة التطبيق."
    );
  }
}

// =====================================================
// CODE HELPERS
// =====================================================

function normalizeCode(value) {
  return String(value || "").trim().toUpperCase();
}

function validateCode(code) {
  if (!/^[A-F0-9]{24}$/.test(code)) {
    throw new HttpsError(
      "invalid-argument",
      "رمز الدخول غير صحيح."
    );
  }
}

function getCodeReference(data) {
  const codeId = String(data?.codeId || "").trim();

  if (codeId) {
    if (!/^[a-fA-F0-9]{64}$/.test(codeId)) {
      throw new HttpsError(
        "invalid-argument",
        "معرّف الرمز غير صحيح."
      );
    }

    return ACCESS_CODES.doc(codeId.toLowerCase());
  }

  const code = normalizeCode(data?.code);
  validateCode(code);

  return ACCESS_CODES.doc(hashCode(code));
}

function timestampToMillis(value) {
  if (value && typeof value.toMillis === "function") {
    return value.toMillis();
  }

  return null;
}

// =====================================================
// APP STATUS
// =====================================================

exports.getAppStatus = onCall(
  { region: REGION },
  async () => {
    const snap = await APP_SETTINGS_REF.get();
    const data = snap.exists ? snap.data() : {};

    return {
      maintenanceEnabled:
        data.maintenanceEnabled === true,

      maintenanceMessage:
        data.maintenanceMessage ||
        DEFAULT_MAINTENANCE_MESSAGE,

      forceUpdateEnabled:
        data.forceUpdateEnabled === true,

      latestVersionCode:
        Number(data.latestVersionCode || 1),

      latestVersionName:
        data.latestVersionName || "1.0.0",

      downloadUrl:
        data.downloadUrl || "",

      updateMessage:
        data.updateMessage || DEFAULT_UPDATE_MESSAGE
    };
  }
);

// =====================================================
// MAINTENANCE MODE
// =====================================================

exports.setMaintenanceMode = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const enabled = request.data?.enabled;

    if (typeof enabled !== "boolean") {
      throw new HttpsError(
        "invalid-argument",
        "حالة الصيانة غير صحيحة."
      );
    }

    const message = String(
      request.data?.message || DEFAULT_MAINTENANCE_MESSAGE
    ).trim().slice(0, 300);

    await APP_SETTINGS_REF.set(
      {
        maintenanceEnabled: enabled,
        maintenanceMessage: message,
        updatedAt: serverTime(),
        updatedBy: request.auth.uid
      },
      { merge: true }
    );

    return {
      success: true,
      maintenanceEnabled: enabled
    };
  }
);

// =====================================================
// FORCE UPDATE SETTINGS
// =====================================================

exports.setForceUpdate = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const enabled = request.data?.enabled;
    const versionCode = Number(request.data?.versionCode);

    const versionName = String(
      request.data?.versionName || ""
    ).trim();

    const downloadUrl = String(
      request.data?.downloadUrl || ""
    ).trim();

    const message = String(
      request.data?.message || DEFAULT_UPDATE_MESSAGE
    ).trim().slice(0, 300);

    if (typeof enabled !== "boolean") {
      throw new HttpsError(
        "invalid-argument",
        "حالة التحديث غير صحيحة."
      );
    }

    if (
      !Number.isSafeInteger(versionCode) ||
      versionCode < 1
    ) {
      throw new HttpsError(
        "invalid-argument",
        "رقم الإصدار غير صحيح."
      );
    }

    if (
      !versionName ||
      versionName.length > 30
    ) {
      throw new HttpsError(
        "invalid-argument",
        "اسم الإصدار غير صحيح."
      );
    }

    let parsedUrl;

    try {
      parsedUrl = new URL(downloadUrl);
    } catch (_) {
      throw new HttpsError(
        "invalid-argument",
        "رابط التحميل غير صحيح."
      );
    }

    if (
      parsedUrl.protocol !== "https:" ||
      downloadUrl.length > 2048
    ) {
      throw new HttpsError(
        "invalid-argument",
        "يجب استخدام رابط تحميل HTTPS."
      );
    }

    await APP_SETTINGS_REF.set(
      {
        forceUpdateEnabled: enabled,
        latestVersionCode: versionCode,
        latestVersionName: versionName,
        downloadUrl: downloadUrl,
        updateMessage: message,
        updatedAt: serverTime(),
        updatedBy: request.auth.uid
      },
      { merge: true }
    );

    return {
      success: true,
      forceUpdateEnabled: enabled,
      latestVersionCode: versionCode,
      latestVersionName: versionName
    };
  }
);

// =====================================================
// ACTIVATE CODE
// ONE FIREBASE UID PER CODE
// =====================================================

exports.activateCode = onCall(
  { region: REGION },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError(
        "unauthenticated",
        "يجب تسجيل الدخول أولاً."
      );
    }

    if (
      request.auth.token.firebase?.sign_in_provider !==
      "anonymous"
    ) {
      throw new HttpsError(
        "permission-denied",
        "يلزم تسجيل الدخول المجهول."
      );
    }

    const code = normalizeCode(request.data?.code);
    validateCode(code);

    const deviceName = String(
      request.data?.deviceName || "جهاز غير معروف"
    ).trim().slice(0, 100);

    const versionCode = Number(request.data?.versionCode);

    const codeRef = ACCESS_CODES.doc(hashCode(code));
    const uid = request.auth.uid;

    return db.runTransaction(async (tx) => {
      const settingsSnap = await tx.get(APP_SETTINGS_REF);

      const settings = settingsSnap.exists
        ? settingsSnap.data()
        : {};

      // MAINTENANCE CHECK

      if (settings.maintenanceEnabled === true) {
        throw new HttpsError(
          "unavailable",
          settings.maintenanceMessage ||
            DEFAULT_MAINTENANCE_MESSAGE
        );
      }

      // FORCE UPDATE CHECK

      if (settings.forceUpdateEnabled === true) {
        const latestVersion = Number(
          settings.latestVersionCode || 1
        );

        if (
          !Number.isSafeInteger(versionCode) ||
          versionCode < 1
        ) {
          throw new HttpsError(
            "failed-precondition",
            "يلزم تحديث التطبيق للمتابعة."
          );
        }

        if (versionCode < latestVersion) {
          throw new HttpsError(
            "failed-precondition",
            settings.updateMessage ||
              DEFAULT_UPDATE_MESSAGE,
            {
              updateRequired: true,
              latestVersionCode: latestVersion,
              latestVersionName:
                settings.latestVersionName || "1.0.0",
              downloadUrl: settings.downloadUrl || ""
            }
          );
        }
      }

      const codeSnap = await tx.get(codeRef);

      if (!codeSnap.exists) {
        throw new HttpsError(
          "not-found",
          "رمز الدخول غير موجود."
        );
      }

      const data = codeSnap.data();

      if (data.active !== true) {
        throw new HttpsError(
          "permission-denied",
          "رمز الدخول معطّل."
        );
      }

      if (
        data.expiresAt &&
        typeof data.expiresAt.toMillis === "function" &&
        data.expiresAt.toMillis() < Date.now()
      ) {
        throw new HttpsError(
          "deadline-exceeded",
          "انتهت صلاحية رمز الدخول."
        );
      }

      // DEVICE BINDING

      if (data.uid && data.uid !== uid) {
        throw new HttpsError(
          "permission-denied",
          "هذا الرمز مرتبط بجهاز آخر."
        );
      }

      if (!data.uid) {
        tx.update(codeRef, {
          uid: uid,
          activatedAt: serverTime()
        });
      }

      // LOGIN LOG

      const loginRef = codeRef
        .collection("loginLogs")
        .doc();

      const personName =
        data.personName || "ضيف NOVA";

      tx.set(loginRef, {
        uid: uid,
        deviceName: deviceName,
        personName: personName,
        loggedAt: serverTime()
      });

      return {
        success: true,
        personName: personName
      };
    });
  }
);

// =====================================================
// CREATE ACCESS CODE
// =====================================================

exports.createAccessCode = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const personName = String(
      request.data?.personName || ""
    ).trim().slice(0, 100);

    if (!personName) {
      throw new HttpsError(
        "invalid-argument",
        "اكتب اسم صاحب الرمز."
      );
    }

    const code = crypto
      .randomBytes(12)
      .toString("hex")
      .toUpperCase();

    await ACCESS_CODES
      .doc(hashCode(code))
      .set({
        personName: personName,
        active: true,
        uid: null,
        createdAt: serverTime(),
        expiresAt: null
      });

    return {
      success: true,
      code: code,
      personName: personName
    };
  }
);

// =====================================================
// LIST ACCESS CODES
// =====================================================

exports.listAccessCodes = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const snapshot = await ACCESS_CODES.get();

    const codes = snapshot.docs.map((doc) => {
      const data = doc.data();

      return {
        id: doc.id,

        // لا نعيد الرمز السري بعد الإنشاء
        code: "",

        personName:
          data.personName || "بدون اسم",

        active:
          data.active === true,

        uid:
          data.uid || null,

        createdAt:
          timestampToMillis(data.createdAt),

        activatedAt:
          timestampToMillis(data.activatedAt),

        expiresAt:
          timestampToMillis(data.expiresAt)
      };
    });

    codes.sort(
      (a, b) =>
        (b.createdAt || 0) - (a.createdAt || 0)
    );

    return { codes };
  }
);

// =====================================================
// LOGIN LOGS
// =====================================================

exports.getCodeLoginLogs = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const codeRef = getCodeReference(request.data);

    const codeSnap = await codeRef.get();

    if (!codeSnap.exists) {
      throw new HttpsError(
        "not-found",
        "رمز الدخول غير موجود."
      );
    }

    const snapshot = await codeRef
      .collection("loginLogs")
      .orderBy("loggedAt", "desc")
      .limit(500)
      .get();

    const logs = snapshot.docs.map((doc) => {
      const data = doc.data();

      return {
        id: doc.id,
        uid: data.uid || "",
        personName: data.personName || "ضيف NOVA",
        deviceName: data.deviceName || "جهاز غير معروف",
        loggedAt: timestampToMillis(data.loggedAt)
      };
    });

    return { logs };
  }
);

// =====================================================
// ENABLE / DISABLE ACCESS CODE
// =====================================================

exports.setCodeStatus = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const active = request.data?.active;

    if (typeof active !== "boolean") {
      throw new HttpsError(
        "invalid-argument",
        "حالة الرمز غير صحيحة."
      );
    }

    const codeRef = getCodeReference(request.data);

    const snap = await codeRef.get();

    if (!snap.exists) {
      throw new HttpsError(
        "not-found",
        "رمز الدخول غير موجود."
      );
    }

    await codeRef.update({
      active: active,
      updatedAt: serverTime()
    });

    return {
      success: true,
      active: active
    };
  }
);

// =====================================================
// DELETE ACCESS CODE AND LOGIN LOGS
// =====================================================

exports.deleteAccessCode = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const codeRef = getCodeReference(request.data);

    const snap = await codeRef.get();

    if (!snap.exists) {
      throw new HttpsError(
        "not-found",
        "رمز الدخول غير موجود."
      );
    }

    // تعطيل الرمز أولاً لمنع تسجيل دخول جديد
    await codeRef.update({
      active: false,
      updatedAt: serverTime()
    });

    // حذف السجلات على دفعات
    const logsRef = codeRef.collection("loginLogs");

    while (true) {
      const logs = await logsRef.limit(400).get();

      if (logs.empty) {
        break;
      }

      const batch = db.batch();

      logs.docs.forEach((doc) => {
        batch.delete(doc.ref);
      });

      await batch.commit();
    }

    await codeRef.delete();

    return {
      success: true
    };
  }
);
