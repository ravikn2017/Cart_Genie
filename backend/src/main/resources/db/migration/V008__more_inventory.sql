UPDATE inventory
SET image_url = 'https://images.unsplash.com/photo-1527864550417-7fd91fc51a46?auto=format&fit=crop&w=1200&q=80'
WHERE sku = 'MOUSE';

UPDATE inventory
SET image_url = 'https://images.unsplash.com/photo-1511467687858-23d96c32e4ae?auto=format&fit=crop&w=1200&q=80'
WHERE sku = 'KEYBOARD';

UPDATE inventory
SET image_url = 'https://images.unsplash.com/photo-1518455027359-f3f8164ba6bd?auto=format&fit=crop&w=1200&q=80'
WHERE sku = 'DESK';

INSERT INTO inventory (sku, name, description, brand, category, image_url, price_cents, stock_quantity)
SELECT
    seed.sku,
    seed.name,
    seed.description,
    seed.brand,
    seed.category,
    seed.image_url,
    seed.price_cents,
    seed.stock_quantity
FROM (
    VALUES
        (
            'LAMP',
            'Desk lamp',
            'Brass task lamp with a warm shade',
            'Schoolhouse',
            'Lighting',
            'https://images.unsplash.com/photo-1507473885765-e6ed057f782c?auto=format&fit=crop&w=1200&q=80',
            8900,
            24
        ),
        (
            'HEADPHONES',
            'Headphones',
            'Over-ear headphones for a quiet desk',
            'Sony',
            'Electronics',
            'https://images.unsplash.com/photo-1505740420928-5e560c06d30e?auto=format&fit=crop&w=1200&q=80',
            14900,
            18
        ),
        (
            'CHAIR',
            'Desk chair',
            'Upholstered chair with a light wood frame',
            'Article',
            'Furniture',
            'https://images.unsplash.com/photo-1580480055273-228ff5388ef8?auto=format&fit=crop&w=1200&q=80',
            42000,
            8
        ),
        (
            'NOTEBOOK',
            'Notebook',
            'Clothbound notebook for lists and sketches',
            'Moleskine',
            'Stationery',
            'https://images.unsplash.com/photo-1517842645767-c639042777db?auto=format&fit=crop&w=1200&q=80',
            1800,
            40
        ),
        (
            'MUG',
            'Mug',
            'Stoneware mug for the second cup',
            'Fellow',
            'Kitchen',
            'https://images.unsplash.com/photo-1514228742587-6b1558fcca3d?auto=format&fit=crop&w=1200&q=80',
            2400,
            36
        ),
        (
            'PLANT',
            'Desk plant',
            'A small leafy plant in a ceramic pot',
            'The Sill',
            'Decor',
            'https://images.unsplash.com/photo-1485955900006-10f4d324d411?auto=format&fit=crop&w=1200&q=80',
            3600,
            22
        )
) AS seed(sku, name, description, brand, category, image_url, price_cents, stock_quantity)
WHERE NOT EXISTS (
    SELECT 1 FROM inventory WHERE inventory.sku = seed.sku
);
