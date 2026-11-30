// mongosh demo for the lunch and learn:
//   docker compose exec mongo mongosh hotel --quiet --file /dev/stdin < migration/demo-queries.js

const section = (title) => print(`\n=== ${title} ${"=".repeat(Math.max(0, 60 - title.length))}`);

section("1. One booking = one document (no JOIN, no call to the User Service)");
printjson(db.bookings.findOne({ _id: 4 }));

section("2. Availability check the service runs before every booking, served by an index");
const overlap = {
  roomId: 7,
  checkOutDate: { $gt: ISODate("2026-12-30") },
  checkInDate: { $lt: ISODate("2027-01-01") },
};
print(`overlapping bookings: ${db.bookings.countDocuments(overlap)}`);
const plan = db.bookings.find(overlap).explain("executionStats");
const stage = (s) => (s.inputStage ? stage(s.inputStage) : s);
const winning = stage(plan.queryPlanner.winningPlan.queryPlan || plan.queryPlanner.winningPlan);
print(`plan: ${winning.stage} on ${winning.indexName}, docs examined: ${plan.executionStats.totalDocsExamined}`);

section("3. Reporting: revenue and nights by room type (was a JOIN + GROUP BY)");
db.bookings.aggregate([
  { $group: { _id: "$room.type", bookings: { $sum: 1 }, nights: { $sum: "$nights" }, revenue: { $sum: "$totalPrice" } } },
  { $sort: { revenue: -1 } },
]).forEach((r) => print(`${r._id.padEnd(9)} bookings ${String(r.bookings).padStart(4)}  nights ${String(r.nights).padStart(5)}  revenue ${r.revenue}`));

section("4. Top guests by spend (username is embedded, so no cross-service lookup)");
db.bookings.aggregate([
  { $group: { _id: "$guest.username", stays: { $sum: 1 }, spend: { $sum: "$totalPrice" } } },
  { $sort: { spend: -1 } },
  { $limit: 3 },
]).forEach((r) => print(`${String(r._id).padEnd(8)} stays ${String(r.stays).padStart(4)}  spend ${r.spend}`));

section("5. Flexible schema: add a field to one booking, no ALTER TABLE or migration");
db.bookings.updateOne({ _id: 4 }, { $set: { specialRequests: ["late checkout", "sea view"] } });
printjson(db.bookings.findOne({ _id: 4 }, { room: 1, guest: 1, specialRequests: 1 }));
db.bookings.updateOne({ _id: 4 }, { $unset: { specialRequests: "" } });
