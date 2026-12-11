// Sends an instant push to every other member of a book when someone adds a transaction.
// Deploy: cd functions && npm install && cd .. && firebase deploy --only functions
// Then turn on "Instant push (Cloud Functions)" in the app's More tab.
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

initializeApp();
const db = getFirestore();

const SYMBOLS = { BDT: "৳", USD: "$", EUR: "€", GBP: "£", INR: "₹", JPY: "¥" };

exports.notifyNewTransaction = onDocumentCreated(
  "books/{bookId}/transactions/{txId}",
  async (event) => {
    const tx = event.data && event.data.data();
    if (!tx) return;
    const { bookId, txId } = event.params;
    const bookSnap = await db.doc(`books/${bookId}`).get();
    if (!bookSnap.exists) return;
    const book = bookSnap.data();

    const others = (book.memberIds || []).filter((id) => id !== tx.createdBy);
    if (others.length === 0) return;

    const userDocs = await Promise.all(others.map((id) => db.doc(`users/${id}`).get()));
    const tokenOwners = [];
    userDocs.forEach((d) => (d.get("fcmTokens") || []).forEach((t) => tokenOwners.push({ uid: d.id, t })));
    if (tokenOwners.length === 0) return;

    const symbol = SYMBOLS[book.currency] || (book.currency + " ");
    const amount = `${symbol}${Number(tx.amount).toLocaleString("en-US", { maximumFractionDigits: 2 })}`;
    const who = tx.createdByName || "Someone";
    const verb = tx.type === "income" ? "added income" : "spent";
    const what = tx.title || tx.categoryId || "";

    const res = await getMessaging().sendEachForMulticast({
      tokens: tokenOwners.map((o) => o.t),
      data: {
        title: `${who} ${verb} ${amount}`,
        body: `${what} · ${book.emoji || ""} ${book.name}`,
        bookId,
        txId,
      },
      android: { priority: "high" },
    });

    // Drop tokens of uninstalled apps.
    const cleanups = [];
    res.responses.forEach((r, i) => {
      const code = r.error && r.error.code;
      if (code === "messaging/registration-token-not-registered" || code === "messaging/invalid-registration-token") {
        const o = tokenOwners[i];
        cleanups.push(db.doc(`users/${o.uid}`).update({ fcmTokens: FieldValue.arrayRemove(o.t) }));
      }
    });
    await Promise.all(cleanups);
  }
);
