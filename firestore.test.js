const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validProfilePayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    displayName: "Driver One",
    coreBalance: 25000.0,
    totalDistanceKm: 0.0,
    activeCarId: "",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validCarPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    carModelId: "mazda_mx5_nd",
    purchasedPrice: 28900.0,
    odometerKm: 0.0,
    transmissionMode: "MANUAL",
    ecuLevel: 0,
    forcedInductionLevel: 0,
    exhaustLevel: 0,
    transmissionLevel: 0,
    weightLevel: 0,
    tiresBrakesLevel: 0,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("Unauthenticated user: cannot read or write user profile or garage", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("garage").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("garage")
      .doc("car_1")
      .set(validCarPayload(ALICE_UID))
  );
});

test("Owner: can create and partially update profile with core balance and activeCarId", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(profileRef.set(validProfilePayload(ALICE_UID)));
  await assertSucceeds(
    profileRef.update({
      coreBalance: 26500.5,
      totalDistanceKm: 14.2,
      activeCarId: "car_1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject negative coreBalance
  await assertFails(
    profileRef.update({
      coreBalance: -100.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    profileRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    profileRef.update({
      coreBalance: 27000.0,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Owner: can buy car, list empty/populated garage, and upgrade in real time", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const garageCol = aliceDb.collection("users").doc(ALICE_UID).collection("garage");

  // Empty garage list succeeds without undefined property error
  await assertSucceeds(garageCol.get());

  // Create car with full mechanical health & drag PB fields (no @DocumentId `id` field)
  await assertSucceeds(
    garageCol.doc("car_1").set(
      validCarPayload(ALICE_UID, {
        engineHealthPct: 100.0,
        gearboxHealthPct: 100.0,
        bestZeroToHundredSec: 0.0,
        bestQuarterMileSec: 0.0,
      })
    )
  );

  // Legacy car payload without optional health/drag fields still succeeds
  await assertSucceeds(garageCol.doc("car_legacy").set(validCarPayload(ALICE_UID)));

  // Populated garage list succeeds
  await assertSucceeds(garageCol.get());

  // Real-time upgrade + transmission swap + odometer + mechanical health + drag PB update
  await assertSucceeds(
    garageCol.doc("car_1").update({
      ecuLevel: 2,
      forcedInductionLevel: 1,
      transmissionMode: "AUTOMATIC",
      odometerKm: 42.5,
      engineHealthPct: 68.4,
      gearboxHealthPct: 51.0,
      bestZeroToHundredSec: 3.45,
      bestQuarterMileSec: 11.42,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Legacy car adding health and drag PB fields succeeds
  await assertSucceeds(
    garageCol.doc("car_legacy").update({
      engineHealthPct: 92.0,
      gearboxHealthPct: 84.5,
      bestZeroToHundredSec: 4.12,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject upgrade stage > 3
  await assertFails(
    garageCol.doc("car_1").update({
      ecuLevel: 4,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid health (< 0 or > 100) and invalid drag times (< 0 or > 999)
  await assertFails(
    garageCol.doc("car_1").update({
      engineHealthPct: -5.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    garageCol.doc("car_1").update({
      gearboxHealthPct: 105.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    garageCol.doc("car_1").update({
      bestZeroToHundredSec: -0.5,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    garageCol.doc("car_1").update({
      bestQuarterMileSec: 1200.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid transmission mode
  await assertFails(
    garageCol.doc("car_1").update({
      transmissionMode: "CVT_HACK",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId `id` field injection or ghost fields
  await assertFails(
    garageCol.doc("car_2").set(validCarPayload(ALICE_UID, { id: "car_2" }))
  );
  await assertFails(
    garageCol.doc("car_3").set(validCarPayload(ALICE_UID, { isAdmin: true }))
  );

  // Reject mutating immutable purchasedPrice or carModelId
  await assertFails(
    garageCol.doc("car_1").update({
      purchasedPrice: 0.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Bob cannot read, list, create, or update Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID));
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("garage")
      .doc("car_1")
      .set(validCarPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ coreBalance: 0.0 })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("garage").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("garage")
      .doc("car_1")
      .update({ ecuLevel: 3 })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("garage")
      .doc("car_bob")
      .set(validCarPayload(BOB_UID))
  );
});

test("Owner: can create and settle hourly rental pass, while invalid rental fields are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const garageCol = aliceDb.collection("users").doc(ALICE_UID).collection("garage");
  const expiresAt = Date.now() + 3600 * 1000;

  await assertSucceeds(
    garageCol.doc("rental_1").set(
      validCarPayload(ALICE_UID, {
        carModelId: "bugatti_chiron_pur_sport",
        purchasedPrice: 61200.0,
        engineHealthPct: 100.0,
        gearboxHealthPct: 100.0,
        rentalPass: true,
        rentalExpiresAtMs: expiresAt,
      })
    )
  );

  // Damage can be recorded on rental pass
  await assertSucceeds(
    garageCol.doc("rental_1").update({
      engineHealthPct: 62.5,
      gearboxHealthPct: 48.0,
      odometerKm: 12.4,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Rental pass flags cannot be mutated after creation
  await assertFails(
    garageCol.doc("rental_1").update({
      rentalPass: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject negative expiry or non-bool rentalPass
  await assertFails(
    garageCol.doc("rental_bad").set(
      validCarPayload(ALICE_UID, {
        rentalPass: true,
        rentalExpiresAtMs: -100,
      })
    )
  );
  await assertFails(
    garageCol.doc("rental_bad2").set(
      validCarPayload(ALICE_UID, {
        rentalPass: "true",
        rentalExpiresAtMs: expiresAt,
      })
    )
  );

  // Owner can set rental cooldown on profile and delete rental on expiry/return
  const aliceProfile = aliceDb.collection("users").doc(ALICE_UID);
  await assertSucceeds(aliceProfile.set(validProfilePayload(ALICE_UID)));
  await assertSucceeds(
    aliceProfile.update({
      nextRentalAllowedAtMs: Date.now() + 900000,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceProfile.update({
      nextRentalAllowedAtMs: -1,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(garageCol.doc("rental_1").delete());
});

