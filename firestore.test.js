const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_arshad_001";
const ALICE_UID = "customer_alice_123";
const BOB_UID = "customer_bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function adminFirestore() {
  return testEnv.authenticatedContext(ADMIN_UID, { isAdmin: true }).firestore();
}

function userFirestore(uid) {
  return testEnv.authenticatedContext(uid, { isAdmin: false }).firestore();
}

function unauthFirestore() {
  return testEnv.unauthenticatedContext().firestore();
}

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

test("Flash Sales: admin can create/update/toggle/delete; non-admin cannot write; public can read", async () => {
  const now = Date.now();
  const created = new Date(now - 2000);
  const salePayload = {
    title: "Eid Flash Drop",
    startTimeMs: now - 60000,
    endTimeMs: now + 3600000,
    isManuallyActive: true,
    items: [
      {
        productId: 101,
        productSupabaseId: "supa-prod-101",
        productName: "2PC Printed Co-Ord Set",
        productImage: "https://example.com/img.jpg",
        originalPrice: 2650,
        discountPercent: 20,
        salePrice: 2120,
        isItemActive: true,
      },
    ],
    createdAt: created,
    updatedAt: created,
  };

  await assertFails(unauthFirestore().collection("flash_sales").doc("fs_1").set(salePayload));
  await assertFails(userFirestore(ALICE_UID).collection("flash_sales").doc("fs_1").set(salePayload));

  await assertSucceeds(adminFirestore().collection("flash_sales").doc("fs_1").set(salePayload));
  await assertSucceeds(unauthFirestore().collection("flash_sales").orderBy("endTimeMs").get());

  // Partial toggle update preserves createdAt
  await assertSucceeds(
    adminFirestore().collection("flash_sales").doc("fs_1").update({
      isManuallyActive: false,
      updatedAt: new Date(now - 500),
    })
  );

  // Reject mutating createdAt or invalid time window
  await assertFails(
    adminFirestore().collection("flash_sales").doc("fs_1").update({
      createdAt: new Date(now - 100),
      updatedAt: new Date(now - 100),
    })
  );
  await assertFails(
    adminFirestore().collection("flash_sales").doc("fs_bad").set({
      ...salePayload,
      endTimeMs: salePayload.startTimeMs - 10,
    })
  );
  await assertSucceeds(adminFirestore().collection("flash_sales").doc("fs_1").delete());
});

test("Banners: admin full CRUD with buttonText; non-admin denied write; public read works", async () => {
  const ts = new Date(Date.now() - 2000);
  const bannerPayload = {
    title: "Luxury Lawn Arrivals",
    subtitle: "Flat 20% off",
    buttonText: "Shop Now",
    targetCategory: "women",
    imageResName: "https://example.com/banner.jpg",
    sortOrder: 1,
    isActive: true,
    createdAt: ts,
    updatedAt: ts,
  };

  await assertFails(userFirestore(ALICE_UID).collection("banners").doc("b_1").set(bannerPayload));
  await assertSucceeds(adminFirestore().collection("banners").doc("b_1").set(bannerPayload));
  await assertSucceeds(unauthFirestore().collection("banners").orderBy("sortOrder").get());

  await assertSucceeds(
    adminFirestore().collection("banners").doc("b_1").update({
      isActive: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(adminFirestore().collection("banners").doc("b_1").delete());
});

test("Coupons: admin list/CRUD works; customer can get active coupon by exact code but cannot list or read paused coupons", async () => {
  const ts = new Date(Date.now() - 2000);
  const activeCoupon = {
    code: "EID20",
    discountType: "PERCENTAGE",
    discountValue: 20,
    minOrderAmount: 2000,
    maxDiscount: 500,
    expiryDate: "31 Dec 2026",
    usageLimit: 100,
    isActive: true,
    createdAt: ts,
    updatedAt: ts,
  };
  const pausedCoupon = {
    ...activeCoupon,
    code: "SECRET50",
    isActive: false,
  };

  await assertSucceeds(adminFirestore().collection("coupons").doc("EID20").set(activeCoupon));
  await assertSucceeds(adminFirestore().collection("coupons").doc("SECRET50").set(pausedCoupon));

  // Admin can list and update
  await assertSucceeds(adminFirestore().collection("coupons").get());

  // Customer/unauth can lookup active coupon by exact code
  await assertSucceeds(unauthFirestore().collection("coupons").doc("EID20").get());
  await assertSucceeds(userFirestore(ALICE_UID).collection("coupons").doc("EID20").get());

  // Customer/unauth CANNOT list all coupons or read paused coupon
  await assertFails(unauthFirestore().collection("coupons").get());
  await assertFails(userFirestore(ALICE_UID).collection("coupons").get());
  await assertFails(userFirestore(ALICE_UID).collection("coupons").doc("SECRET50").get());
  await assertFails(userFirestore(ALICE_UID).collection("coupons").doc("CUSTOM").set(activeCoupon));
});

test("AppSettings: store_config public get, admin update only, no delete, non-store_config blocked", async () => {
  const settingsPayload = {
    whatsappNumber: "03413399629",
    supportEmail: "info@arshadcollection.store",
    currencySymbol: "PKR",
    defaultDeliveryFee: 200,
    freeDeliveryThreshold: 3000,
    isFreeDeliveryEnabled: true,
    freeDeliveryProgressMessage: "Add {amount} more for FREE Delivery.",
    freeDeliveryUnlockedMessage: "Congratulations! You have unlocked FREE Delivery!",
    isMaintenanceMode: false,
    aboutText: "Arshad Collection store.",
    tagline: "Style • Quality • Trust",
    ownerName: "Arshad Ahmed",
    storeLocation: "Mithi, Sindh",
    websiteUrl: "https://www.arshadcollection.store",
    isCodEnabled: true,
    isBankTransferEnabled: true,
    isJazzCashEnabled: true,
    isEasyPaisaEnabled: true,
    bankName: "Meezan Bank",
    bankAccountTitle: "Arshad Collection",
    bankAccountNumber: "0123456789",
    bankIban: "PK00MEZN0001",
    jazzCashNumber: "03413399629",
    jazzCashAccountTitle: "Arshad Collection",
    easyPaisaNumber: "03413399629",
    easyPaisaAccountTitle: "Arshad Collection",
    paymentInstructions: "WhatsApp receipt.",
    updatedAt: new Date(Date.now() - 1000),
  };

  await assertFails(userFirestore(ALICE_UID).collection("app_settings").doc("store_config").set(settingsPayload));
  await assertFails(adminFirestore().collection("app_settings").doc("other_doc").set(settingsPayload));
  await assertSucceeds(adminFirestore().collection("app_settings").doc("store_config").set(settingsPayload));
  await assertSucceeds(unauthFirestore().collection("app_settings").doc("store_config").get());
  await assertFails(adminFirestore().collection("app_settings").doc("store_config").delete());
});

test("Return & Exchange Requests: customer owner isolation + admin full moderation", async () => {
  const ts = new Date(Date.now() - 2000);
  const reqPayload = {
    userId: ALICE_UID,
    orderNumber: "ORD-2026-1001",
    customerName: "Alice Khan",
    customerPhone: "03001234567",
    customerEmail: "alice@example.com",
    requestType: "EXCHANGE",
    reason: "Size issue",
    details: "Need Large instead of Medium",
    status: "PENDING",
    adminNotes: "",
    createdAt: ts,
    updatedAt: ts,
  };

  await assertFails(unauthFirestore().collection("return_exchange_requests").doc("r1").set(reqPayload));
  // Spoofing APPROVED status or another userId rejected
  await assertFails(
    userFirestore(ALICE_UID).collection("return_exchange_requests").doc("r1").set({
      ...reqPayload,
      status: "APPROVED",
    })
  );
  await assertFails(
    userFirestore(BOB_UID).collection("return_exchange_requests").doc("r1").set(reqPayload)
  );

  // Alice creates valid return request
  await assertSucceeds(userFirestore(ALICE_UID).collection("return_exchange_requests").doc("r1").set(reqPayload));

  // Alice can query her own requests; Bob & unfiltered queries fail
  await assertSucceeds(
    userFirestore(ALICE_UID).collection("return_exchange_requests").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(userFirestore(ALICE_UID).collection("return_exchange_requests").get());
  await assertFails(userFirestore(BOB_UID).collection("return_exchange_requests").doc("r1").get());
  await assertFails(
    userFirestore(ALICE_UID).collection("return_exchange_requests").doc("r1").update({
      status: "APPROVED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Admin can list all and update status
  await assertSucceeds(adminFirestore().collection("return_exchange_requests").get());
  await assertSucceeds(
    adminFirestore().collection("return_exchange_requests").doc("r1").update({
      status: "APPROVED",
      adminNotes: "Pickup scheduled",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Account Deletion Requests: customer creates PENDING_REVIEW; admin reviews with reviewedAt", async () => {
  const ts = new Date(Date.now() - 2000);
  const delPayload = {
    userId: ALICE_UID,
    userEmail: "alice@example.com",
    username: "alice_k",
    reason: "No longer needed",
    status: "PENDING_REVIEW",
    adminNotes: "",
    createdAt: ts,
    updatedAt: ts,
  };

  await assertFails(unauthFirestore().collection("account_deletion_requests").doc("d1").set(delPayload));
  await assertFails(
    userFirestore(BOB_UID).collection("account_deletion_requests").doc("d1").set(delPayload)
  );
  await assertSucceeds(userFirestore(ALICE_UID).collection("account_deletion_requests").doc("d1").set(delPayload));

  // Owner scoped list succeeds, unfiltered fails, cross-user fails
  await assertSucceeds(
    userFirestore(ALICE_UID).collection("account_deletion_requests").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(userFirestore(ALICE_UID).collection("account_deletion_requests").get());
  await assertFails(userFirestore(BOB_UID).collection("account_deletion_requests").doc("d1").get());

  // Admin approves deletion & sets reviewedAt
  await assertSucceeds(adminFirestore().collection("account_deletion_requests").get());
  await assertSucceeds(
    adminFirestore().collection("account_deletion_requests").doc("d1").update({
      status: "COMPLETED",
      adminNotes: "Data removed per request",
      reviewedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Google Sign-In Fallback: verified store admin email succeeds without isAdmin claim; unverified email denied", async () => {
  const ts = new Date(Date.now() - 2000);
  const bannerPayload = {
    title: "Google Auth Fallback Banner",
    subtitle: "Verified via Google Sign-In",
    buttonText: "Shop Now",
    targetCategory: "women",
    imageResName: "https://example.com/google-banner.jpg",
    sortOrder: 2,
    isActive: true,
    createdAt: ts,
    updatedAt: ts,
  };

  const verifiedGmailAdmin = testEnv
    .authenticatedContext("google_admin_gmail", {
      email: "info.arshadcollection@gmail.com",
      email_verified: true,
    })
    .firestore();

  const verifiedStoreAdmin = testEnv
    .authenticatedContext("google_admin_store", {
      email: "info@arshadcollection.store",
      email_verified: true,
    })
    .firestore();

  const unverifiedSpoofAdmin = testEnv
    .authenticatedContext("google_spoof_unverified", {
      email: "info.arshadcollection@gmail.com",
      email_verified: false,
    })
    .firestore();

  const googleCustomer = testEnv
    .authenticatedContext("google_customer_1", {
      email: "customer@gmail.com",
      email_verified: true,
    })
    .firestore();

  // Verified admin emails succeed on admin writes even without custom isAdmin claim
  await assertSucceeds(verifiedGmailAdmin.collection("banners").doc("b_google_1").set(bannerPayload));
  await assertSucceeds(verifiedStoreAdmin.collection("banners").doc("b_google_2").set(bannerPayload));

  // Unverified email claim or regular customer email must fail admin writes
  await assertFails(unverifiedSpoofAdmin.collection("banners").doc("b_spoof").set(bannerPayload));
  await assertFails(googleCustomer.collection("banners").doc("b_cust").set(bannerPayload));

  // Google customer can submit & read their own return request cleanly
  const custReturn = {
    userId: "google_customer_1",
    orderNumber: "ORD-G-100",
    customerName: "Ayesha",
    customerPhone: "03009876543",
    customerEmail: "customer@gmail.com",
    requestType: "RETURN",
    reason: "Wrong color",
    details: "Received blue",
    status: "PENDING",
    adminNotes: "",
    createdAt: ts,
    updatedAt: ts,
  };
  await assertSucceeds(googleCustomer.collection("return_exchange_requests").doc("rg1").set(custReturn));
  await assertSucceeds(verifiedGmailAdmin.collection("return_exchange_requests").get());
});

