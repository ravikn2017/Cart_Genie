-- A product has a clean record when it has at least this many reviews and none below this rating.
-- Assistant partial refunds on such a product always wait for a store manager.
-- Zero reviews switches the rule off.
ALTER TABLE refund_policy
    ADD COLUMN clean_record_min_reviews INTEGER NOT NULL DEFAULT 3;

ALTER TABLE refund_policy
    ADD COLUMN clean_record_min_rating INTEGER NOT NULL DEFAULT 4;

ALTER TABLE refund_policy
    ADD CONSTRAINT refund_policy_clean_record_reviews_check
    CHECK (clean_record_min_reviews BETWEEN 0 AND 100);

ALTER TABLE refund_policy
    ADD CONSTRAINT refund_policy_clean_record_rating_check
    CHECK (clean_record_min_rating BETWEEN 1 AND 5);
