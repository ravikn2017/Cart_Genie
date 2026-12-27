ALTER TABLE inventory ADD COLUMN brand VARCHAR(255);
ALTER TABLE inventory ADD COLUMN category VARCHAR(64);
ALTER TABLE inventory ADD COLUMN image_url VARCHAR(2000);

UPDATE inventory
SET brand = 'Logitech',
    category = 'Electronics',
    image_url = 'https://placehold.co/600x400?text=Mouse'
WHERE sku = 'MOUSE';

UPDATE inventory
SET brand = 'Keychron',
    category = 'Electronics',
    image_url = 'https://placehold.co/600x400?text=Keyboard'
WHERE sku = 'KEYBOARD';

UPDATE inventory
SET brand = 'IKEA',
    category = 'Furniture',
    image_url = 'https://placehold.co/600x400?text=Desk'
WHERE sku = 'DESK';

CREATE TABLE product_review_likes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    review_id UUID NOT NULL REFERENCES product_reviews (id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users (id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT product_review_likes_review_user_unique UNIQUE (review_id, user_id)
);

CREATE INDEX idx_product_review_likes_review_id ON product_review_likes (review_id);
