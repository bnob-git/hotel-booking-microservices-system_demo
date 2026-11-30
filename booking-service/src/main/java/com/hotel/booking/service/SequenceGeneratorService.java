package com.hotel.booking.service;

import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/**
 * Atomic per-collection counters in the "counters" collection ({ _id: "bookings", seq: 42 }).
 * Replaces PostgreSQL identity columns so existing numeric ids, URLs and clients keep working.
 */
@Service
public class SequenceGeneratorService {

    static final String COLLECTION = "counters";

    private final MongoOperations mongoOperations;

    public SequenceGeneratorService(MongoOperations mongoOperations) {
        this.mongoOperations = mongoOperations;
    }

    public long next(String sequenceName) {
        Document counter = mongoOperations.findAndModify(
                Query.query(Criteria.where("_id").is(sequenceName)),
                new Update().inc("seq", 1L),
                FindAndModifyOptions.options().returnNew(true).upsert(true),
                Document.class,
                COLLECTION
        );
        return ((Number) counter.get("seq")).longValue();
    }
}
