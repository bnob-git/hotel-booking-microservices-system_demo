package com.hotel.booking.config;

import com.hotel.booking.entity.SequencedDocument;
import com.hotel.booking.service.SequenceGeneratorService;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.mongodb.core.mapping.event.BeforeConvertCallback;
import org.springframework.stereotype.Component;

@Component
public class SequenceIdCallback implements BeforeConvertCallback<SequencedDocument> {

    private final SequenceGeneratorService sequenceGenerator;

    // Lazy: the generator needs MongoTemplate, which itself discovers this callback
    public SequenceIdCallback(@Lazy SequenceGeneratorService sequenceGenerator) {
        this.sequenceGenerator = sequenceGenerator;
    }

    @Override
    public SequencedDocument onBeforeConvert(SequencedDocument document, String collection) {
        if (document.getId() == null) {
            document.setId(sequenceGenerator.next(document.sequenceName()));
        }
        return document;
    }
}
