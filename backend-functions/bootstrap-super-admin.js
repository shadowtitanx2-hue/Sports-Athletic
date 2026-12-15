/**
 * Script administrativo offline/CLI para verificar eltails9000@gmail.com en Firebase Auth
 * y asignar el custom claim SUPER_ADMIN mediante Firebase Admin SDK.
 *
 * Uso (requiere GOOGLE_APPLICATION_CREDENTIALS apuntando a una cuenta de servicio del proyecto):
 *   GOOGLE_APPLICATION_CREDENTIALS=./serviceAccountKey.json node bootstrap-super-admin.js
 */

const { initializeApp, applicationDefault } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

const SUPER_ADMIN_EMAIL = "eltails9000@gmail.com";
const DATABASE_ID = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854";

async function main() {
  initializeApp({ credential: applicationDefault() });
  const auth = getAuth();
  const db = getFirestore(DATABASE_ID);

  let user;
  try {
    user = await auth.getUserByEmail(SUPER_ADMIN_EMAIL);
  } catch (err) {
    if (err.code === "auth/user-not-found") {
      console.log(`La cuenta ${SUPER_ADMIN_EMAIL} aún no existe en Firebase Auth.`);
      console.log("Procedimiento seguro: el propietario debe iniciar sesión una vez con Google Sign-In en la app");
      console.log("o completar el flujo de verificación de correo antes de ejecutar este script.");
      process.exitCode = 2;
      return;
    }
    throw err;
  }

  if (!user.emailVerified) {
    throw new Error(`La cuenta ${SUPER_ADMIN_EMAIL} existe (uid=${user.uid}) pero no tiene emailVerified=true.`);
  }

  await auth.setCustomUserClaims(user.uid, {
    ...(user.customClaims || {}),
    role: "SUPER_ADMIN",
    superAdmin: true,
  });

  await db.collection("superAdmins").doc(user.uid).set(
    {
      email: SUPER_ADMIN_EMAIL,
      grantedByUid: user.uid,
      createdAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );

  await db.collection("users").doc(user.uid).set(
    {
      userId: user.uid,
      email: SUPER_ADMIN_EMAIL,
      nombres: "Administrador",
      apellidos: "principal",
      role: "SUPER_ADMIN",
      status: "ACTIVE",
      activationStatus: "ACTIVATED",
      mustResetAccessCode: false,
      updatedAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );

  const refreshed = await auth.getUser(user.uid);
  console.log("Verificación completada:");
  console.log("  UID:", refreshed.uid);
  console.log("  Email:", refreshed.email, "Verificado:", refreshed.emailVerified);
  console.log("  Custom Claims:", JSON.stringify(refreshed.customClaims));
}

main().catch((err) => {
  console.error("Error verificando SUPER_ADMIN:", err);
  process.exit(1);
});
