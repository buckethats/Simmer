const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_101";
const BOB_UID = "bob_uid_202";
const CHARLIE_UID = "charlie_uid_303";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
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

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("recipes").where("viewerUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(
    unauthDb.collection("folders").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(
    unauthDb.collection("grocery_lists").where("memberUids", "array-contains", ALICE_UID).get()
  );
});

test("User profile: owner create/update/read succeeds; cross-user PII read & ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      name: "Alice Chef",
      email: "alice@example.com",
      measurementSystem: "metric",
      themeMode: "system",
      language: "English",
      notificationsEnabled: true,
      recentSearches: ["pasta"],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      measurementSystem: "imperial",
      recentSearches: ["pasta", "ramen"],
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user read & write rejected (PII isolation)
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ name: "Hacked", updatedAt: pastDate(500) })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );
});

test("Recipes: owner CRUD, filtered queries, per-user state, and shared recipe snapshot", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(10000);

  // Valid Kotlin-mirrored recipe payload (no @DocumentId `id` key)
  await assertSucceeds(
    aliceDb.collection("recipes").doc("rec_1").set({
      ownerId: ALICE_UID,
      title: "Creamy Tomato Rigatoni",
      description: "Quick weeknight pasta",
      sourceUrl: "https://example.com/pasta",
      sourcePlatform: "tiktok",
      creator: "@chefalice",
      prepTimeMinutes: 10,
      cookTimeMinutes: 20,
      totalTimeMinutes: 30,
      servings: 4,
      difficulty: "easy",
      cookingTemperature: "Medium heat",
      ingredients: [
        { name: "rigatoni", quantity: 400, quantitySpecified: true, unit: "g", category: "Pantry" },
        { name: "salt", quantitySpecified: false, unit: "", category: "Pantry" },
      ],
      instructions: ["Boil salted water", "Simmer sauce and toss pasta"],
      categories: ["Dinner"],
      tags: ["pasta", "quick"],
      folderIds: [],
      viewerUids: [ALICE_UID],
      editorUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject payload containing @DocumentId `id` field
  await assertFails(
    aliceDb.collection("recipes").doc("rec_bad").set({
      id: "rec_bad",
      ownerId: ALICE_UID,
      title: "Bad",
      sourcePlatform: "manual",
      servings: 2,
      difficulty: "easy",
      ingredients: [],
      instructions: ["Step 1"],
      categories: [],
      tags: [],
      folderIds: [],
      viewerUids: [ALICE_UID],
      editorUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Filtered query succeeds; unfiltered query fails
  await assertSucceeds(
    aliceDb.collection("recipes").where("viewerUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("recipes").get());

  // Bob cannot read Alice's private recipe
  await assertFails(bobDb.collection("recipes").doc("rec_1").get());

  // Per-user recipe state (favorites, history, cooking checkboxes)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("recipe_states").doc("rec_1").set({
      userId: ALICE_UID,
      recipeId: "rec_1",
      favorite: true,
      checkedIngredients: [0],
      completedSteps: [0],
      lastViewedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("recipe_states").doc("rec_1").get()
  );

  // Shared recipe snapshot: get by ID allowed, list forbidden
  await assertSucceeds(
    aliceDb.collection("shared_recipes").doc("share_rec_1").set({
      ownerId: ALICE_UID,
      recipeId: "rec_1",
      title: "Creamy Tomato Rigatoni",
      sourcePlatform: "tiktok",
      servings: 4,
      difficulty: "easy",
      ingredients: [{ name: "rigatoni", quantity: 400, quantitySpecified: true, unit: "g", category: "Pantry" }],
      instructions: ["Boil salted water"],
      categories: ["Dinner"],
      tags: ["pasta"],
      createdAt: pastDate(1000),
    })
  );
  await assertSucceeds(bobDb.collection("shared_recipes").doc("share_rec_1").get());
  await assertFails(bobDb.collection("shared_recipes").get());
});

test("Folders & shared permissions: invite join, editor vs viewer, and leave folder", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("folders").doc("fold_1").set({
      ownerId: ALICE_UID,
      name: "Weeknight Pasta",
      description: "Quick Italian recipes",
      shared: false,
      memberUids: [ALICE_UID],
      editorUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("folders").doc("fold_1").collection("members").doc(ALICE_UID).set({
      folderId: "fold_1",
      userId: ALICE_UID,
      displayName: "Alice",
      role: "owner",
      memberUids: [ALICE_UID],
      joinedAt: ts,
    })
  );

  // Create viewer invite code
  await assertSucceeds(
    aliceDb.collection("folder_invites").doc("inv_view_1").set({
      folderId: "fold_1",
      folderName: "Weeknight Pasta",
      ownerId: ALICE_UID,
      ownerName: "Alice",
      defaultRole: "viewer",
      active: true,
      createdAt: ts,
    })
  );

  // Bob cannot join without valid invite
  await assertFails(
    bobDb.collection("folders").doc("fold_1").update({
      shared: true,
      memberUids: [ALICE_UID, BOB_UID],
      lastInviteCode: "fake_code",
      updatedAt: pastDate(1000),
    })
  );

  // Bob cannot escalate himself to editor on a viewer invite
  await assertFails(
    bobDb.collection("folders").doc("fold_1").update({
      shared: true,
      memberUids: [ALICE_UID, BOB_UID],
      editorUids: [ALICE_UID, BOB_UID],
      lastInviteCode: "inv_view_1",
      updatedAt: pastDate(1000),
    })
  );

  // Bob joins with viewer invite
  await assertSucceeds(
    bobDb.collection("folders").doc("fold_1").update({
      shared: true,
      memberUids: [ALICE_UID, BOB_UID],
      editorUids: [ALICE_UID],
      lastInviteCode: "inv_view_1",
      updatedAt: pastDate(1000),
    })
  );

  // Bob as viewer can read folder, cannot rename it
  await assertSucceeds(bobDb.collection("folders").doc("fold_1").get());
  await assertFails(
    bobDb.collection("folders").doc("fold_1").update({
      name: "Hijacked Name",
      updatedAt: pastDate(500),
    })
  );

  // Charlie (non-member) cannot read folder
  await assertFails(charlieDb.collection("folders").doc("fold_1").get());

  // Bob leaves folder
  await assertSucceeds(
    bobDb.collection("folders").doc("fold_1").update({
      memberUids: [ALICE_UID],
      editorUids: [ALICE_UID],
      updatedAt: pastDate(400),
    })
  );
  await assertFails(bobDb.collection("folders").doc("fold_1").get());
});

test("Grocery lists & categorized items: owner/member collaboration and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("grocery_lists").doc("list_1").set({
      ownerId: ALICE_UID,
      name: "Weekly Shop",
      memberUids: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("grocery_lists").doc("list_1").collection("items").doc("item_1").set({
      listId: "list_1",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID],
      name: "San Marzano Tomatoes",
      quantity: 2,
      quantitySpecified: true,
      unit: "cans",
      category: "Pantry",
      completed: false,
      sourceRecipeTitle: "Creamy Tomato Rigatoni",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb
      .collection("grocery_lists")
      .doc("list_1")
      .collection("items")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );

  // Bob cannot read or add to Alice's private grocery list
  await assertFails(bobDb.collection("grocery_lists").doc("list_1").get());
  await assertFails(
    bobDb.collection("grocery_lists").doc("list_1").collection("items").doc("item_2").set({
      listId: "list_1",
      ownerId: BOB_UID,
      memberUids: [BOB_UID],
      name: "Chips",
      quantitySpecified: false,
      unit: "",
      category: "Pantry",
      completed: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Alice creates a grocery invite and Bob joins
  await assertSucceeds(
    aliceDb.collection("grocery_invites").doc("grc_1").set({
      listId: "list_1",
      listName: "Weekly Shop",
      ownerId: ALICE_UID,
      ownerName: "Alice",
      active: true,
      createdAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("grocery_lists").doc("list_1").update({
      memberUids: [ALICE_UID, BOB_UID],
      lastInviteCode: "grc_1",
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(bobDb.collection("grocery_lists").doc("list_1").get());
  await assertSucceeds(
    bobDb.collection("grocery_lists").doc("list_1").collection("items").doc("item_2").set({
      listId: "list_1",
      ownerId: BOB_UID,
      memberUids: [ALICE_UID, BOB_UID],
      name: "Olive Oil",
      quantity: 1,
      quantitySpecified: true,
      unit: "bottle",
      category: "Pantry",
      completed: false,
      createdAt: pastDate(400),
      updatedAt: pastDate(400),
    })
  );
});
