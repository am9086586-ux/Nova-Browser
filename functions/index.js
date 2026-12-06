
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const crypto = require("crypto");

admin.initializeApp();

const db = admin.firestore();

const REGION = "europe-west1";
const ADMIN_EMAIL = "am9086586@gmail.com";
const LOGIN_LOG_INTERVAL = 30 * 60 * 1000;

const hashCode = (code) =>
  crypto.createHash("sha256").update(code).digest("hex");

const serverTime = () =>
  admin.firestore.FieldValue.serverTimestamp();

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

// يقبل معرّف الرمز الجديد أو الرمز القديم للتوافق
function getCodeRef(request) {
  const codeId = String(request.data?.codeId || "").trim();

  if (/^[a-f0-9]{64}$/i.test(codeId)) {
    return db.collection("accessCodes").doc(codeId.toLowerCase());
  }

  const code = normalizeCode(request.data?.code);
  validateCode(code);

  return db
    .collection("accessCodes")
    .doc(hashCode(code));
}

// =====================================================
// حالة التطبيق والصيانة والتحديث
// =====================================================

exports.getAppStatus = onCall(
  { region: REGION },
  async () => {
    const snap = await db.collection("settings").doc("app").get();
    const data = snap.exists ? snap.data() : {};

    return {
      maintenanceEnabled: data.maintenanceEnabled === true,

      maintenanceMessage:
        data.maintenanceMessage ||
        "التطبيق تحت الصيانة، حاول لاحقاً.",

      forceUpdateEnabled: data.forceUpdateEnabled === true,

      latestVersionCode:
        data.latestVersionCode || 1,

      latestVersionName:
        data.latestVersionName || "1.0.0",

      downloadUrl:
        data.downloadUrl || "",

      updateMessage:
        data.updateMessage ||
        "يتوفر تحديث جديد للتطبيق."
    };
  }
);

// =====================================================
// تشغيل وإيقاف الصيانة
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
      request.data?.message ||
      "التطبيق تحت الصيانة، حاول لاحقاً."
    ).trim().slice(0, 300);

    await db.collection("settings").doc("app").set(
      {
        maintenanceEnabled: enabled,
        maintenanceMessage: message,
        updatedAt: serverTime(),
        updatedBy: request.auth.uid
      },
      { merge: true }
    );

    return { success: true };
  }
);

// =====================================================
// التحديث الإجباري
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
      request.data?.message ||
      "يرجى تحديث التطبيق للمتابعة."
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

    if (!versionName || versionName.length > 30) {
      throw new HttpsError(
        "invalid-argument",
        "اسم الإصدار غير صحيح."
      );
    }

    if (
      !/^https:\/\/\S+$/i.test(downloadUrl) ||
      downloadUrl.length > 2048
    ) {
      throw new HttpsError(
        "invalid-argument",
        "رابط التحديث يجب أن يكون HTTPS صحيحاً."
      );
    }

    await db.collection("settings").doc("app").set(
      {
        forceUpdateEnabled: enabled,
        latestVersionCode: versionCode,
        latestVersionName: versionName,
        downloadUrl: downloadUrl,
        updateMessage: message,
        updateUpdatedAt: serverTime(),
        updateUpdatedBy: request.auth.uid
      },
      { merge: true }
    );

    return { success: true };
  }
);

// =====================================================
// تفعيل الرمز وربطه بجهاز واحد وتسجيل الدخول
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
      request.auth.token.firebase?.sign_in_provider !== "anonymous"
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

    const codeRef = db
      .collection("accessCodes")
      .doc(hashCode(code));

    const settingsRef = db
      .collection("settings")
      .doc("app");

    return db.runTransaction(async (tx) => {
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

      const uid = request.auth.uid;

      if (data.uid && data.uid !== uid) {
        throw new HttpsError(
          "permission-denied",
          "هذا الرمز مرتبط بجهاز آخر."
        );
      }

      const personName = data.personName || "ضيف NOVA";

      const updateData = {};

      if (!data.uid) {
        updateData.uid = uid;
        updateData.activatedAt = serverTime();
      }

      const lastLoginMillis =
        data.lastLoginAt &&
        typeof data.lastLoginAt.toMillis === "function"
          ? data.lastLoginAt.toMillis()
          : 0;

      const shouldLog =
        !lastLoginMillis ||
        Date.now() - lastLoginMillis >= LOGIN_LOG_INTERVAL;

      if (shouldLog) {
        const loginRef = codeRef
          .collection("loginLogs")
          .doc();

        tx.set(loginRef, {
          uid: uid,
          deviceName: deviceName,
          personName: personName,
          loggedAt: serverTime()
        });

        updateData.lastLoginAt = serverTime();
        updateData.lastDeviceName = deviceName;
      }

      if (Object.keys(updateData).length > 0) {
        tx.update(codeRef, updateData);
      }

      return {
        success: true,
        personName: personName,
        loginLogged: shouldLog
      };
    });
  }
);

// =====================================================
// إنشاء رمز جديد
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

    const codeId = hashCode(code);

    await db
      .collection("accessCodes")
      .doc(codeId)
      .set({
        personName: personName,
        active: true,
        uid: null,
        createdAt: serverTime(),
        expiresAt: null
      });

    // الرمز يظهر للمسؤول مرة واحدة فقط
    return {
      success: true,
      code: code,
      codeId: codeId,
      personName: personName
    };
  }
);

// =====================================================
// جلب جميع الرموز للأدمن
// =====================================================

exports.listAccessCodes = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const snapshot = await db
      .collection("accessCodes")
      .get();

    const codes = snapshot.docs.map((doc) => {
      const data = doc.data();

      return {
        id: doc.id,

        // للتوافق المؤقت مع الرموز القديمة فقط
        code: data.code || "",

        personName: data.personName || "بدون اسم",
        active: data.active === true,
        uid: data.uid || null,

        createdAt: data.createdAt
          ? data.createdAt.toMillis()
          : null,

        activatedAt: data.activatedAt
          ? data.activatedAt.toMillis()
          : null,

        expiresAt: data.expiresAt
          ? data.expiresAt.toMillis()
          : null
      };
    });

    codes.sort(
      (a, b) => (b.createdAt || 0) - (a.createdAt || 0)
    );

    return { codes };
  }
);

// =====================================================
// سجل الدخول المستقل لكل رمز
// =====================================================

exports.getCodeLoginLogs = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const codeRef = getCodeRef(request);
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

        loggedAt: data.loggedAt
          ? data.loggedAt.toMillis()
          : null
      };
    });

    return { logs };
  }
);

// =====================================================
// تفعيل أو تعطيل رمز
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

    const ref = getCodeRef(request);
    const snap = await ref.get();

    if (!snap.exists) {
      throw new HttpsError(
        "not-found",
        "رمز الدخول غير موجود."
      );
    }

    await ref.update({
      active: active,
      updatedAt: serverTime()
    });

    return { success: true };
  }
);

// =====================================================
// حذف رمز وسجلات دخوله
// =====================================================

exports.deleteAccessCode = onCall(
  { region: REGION },
  async (request) => {
    requireAdmin(request);

    const codeRef = getCodeRef(request);
    const snap = await codeRef.get();

    if (!snap.exists) {
      throw new HttpsError(
        "not-found",
        "رمز الدخول غير موجود."
      );
    }

    const logs = await codeRef
      .collection("loginLogs")
      .get();

    // تقسيم الحذف إلى دفعات لتجنب حد 500 عملية
    for (let i = 0; i < logs.docs.length; i += 450) {
      const batch = db.batch();

      logs.docs.slice(i, i + 450).forEach((doc) => {
        batch.delete(doc.ref);
      });

      await batch.commit();
    }

    await codeRef.delete();

    return { success: true };
  }
);
