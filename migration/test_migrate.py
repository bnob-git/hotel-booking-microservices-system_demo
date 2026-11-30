import unittest
from datetime import date, datetime, timezone
from decimal import Decimal

from bson.decimal128 import Decimal128

from migrate import booking_document, room_document

ROOM = {"id": 7, "name": "Suite 301", "type": "SUITE", "price": Decimal("200.00"), "available": True}
BOOKING = {"id": 4, "check_in_date": date(2026, 12, 28), "check_out_date": date(2027, 1, 2),
           "room_id": 7, "user_id": 4}


class TransformTest(unittest.TestCase):

    def test_room_keeps_id_and_exact_price(self):
        self.assertEqual(room_document(ROOM), {
            "_id": 7, "name": "Suite 301", "type": "SUITE",
            "price": Decimal128("200.00"), "available": True,
        })

    def test_booking_embeds_room_guest_and_computed_total(self):
        doc = booking_document(BOOKING, ROOM, "charlie")

        self.assertEqual(doc["_id"], 4)
        self.assertEqual(doc["checkInDate"], datetime(2026, 12, 28, tzinfo=timezone.utc))
        self.assertEqual(doc["checkOutDate"], datetime(2027, 1, 2, tzinfo=timezone.utc))
        self.assertEqual(doc["guest"], {"username": "charlie"})
        self.assertEqual(doc["room"], {"name": "Suite 301", "type": "SUITE", "pricePerNight": Decimal128("200.00")})
        self.assertEqual(doc["nights"], 5)
        self.assertEqual(doc["totalPrice"], Decimal128("1000.00"))

    def test_booking_without_known_user_or_room_keeps_references_only(self):
        doc = booking_document(BOOKING, None, None)

        self.assertEqual(doc["roomId"], 7)
        self.assertEqual(doc["userId"], 4)
        self.assertNotIn("guest", doc)
        self.assertNotIn("room", doc)
        self.assertNotIn("totalPrice", doc)


if __name__ == "__main__":
    unittest.main()
