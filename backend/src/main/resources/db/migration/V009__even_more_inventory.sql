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
            'LAPTOP',
            'Laptop',
            'A slim laptop that stays open on the desk',
            'Apple',
            'Electronics',
            'https://images.unsplash.com/photo-1517336714731-489689fd1ca8?auto=format&fit=crop&w=1200&q=80',
            129900,
            12
        ),
        (
            'MONITOR',
            'Monitor',
            'A wide display for a second screen',
            'Dell',
            'Electronics',
            'https://images.unsplash.com/photo-1527443224154-c4a3942d3acf?auto=format&fit=crop&w=1200&q=80',
            54900,
            10
        ),
        (
            'SPEAKER',
            'Speaker',
            'A small speaker for low music',
            'Sonos',
            'Electronics',
            'https://images.unsplash.com/photo-1608043152269-423dbba4e7e1?auto=format&fit=crop&w=1200&q=80',
            9900,
            20
        ),
        (
            'PEN',
            'Fountain pen',
            'A brass pen for the notebook',
            'Kaweco',
            'Stationery',
            'https://images.unsplash.com/photo-1583485088034-697b5bc54ccd?auto=format&fit=crop&w=1200&q=80',
            4200,
            30
        ),
        (
            'BOOKS',
            'Reading stack',
            'Three clothbound books for the shelf edge',
            'Penguin',
            'Stationery',
            'https://images.unsplash.com/photo-1512820790803-83ca734da794?auto=format&fit=crop&w=1200&q=80',
            2800,
            16
        ),
        (
            'CLOCK',
            'Desk clock',
            'A round clock with a quiet face',
            'Braun',
            'Decor',
            'https://images.unsplash.com/photo-1563861826100-9cb868fdbe1c?auto=format&fit=crop&w=1200&q=80',
            6500,
            14
        ),
        (
            'CAMERA',
            'Instant camera',
            'A small camera for the pinboard',
            'Fujifilm',
            'Electronics',
            'https://images.unsplash.com/photo-1526170375885-4d8ecf77b99f?auto=format&fit=crop&w=1200&q=80',
            7900,
            11
        ),
        (
            'BOTTLE',
            'Water bottle',
            'A steel bottle that stays by the lamp',
            'Hydro Flask',
            'Kitchen',
            'https://images.unsplash.com/photo-1602143407151-7111542de6e8?auto=format&fit=crop&w=1200&q=80',
            3200,
            28
        ),
        (
            'TABLET',
            'Tablet',
            'A tablet for notes beside the keyboard',
            'Apple',
            'Electronics',
            'https://images.unsplash.com/photo-1544244015-0df4b3ffc6b0?auto=format&fit=crop&w=1200&q=80',
            49900,
            9
        )
) AS seed(sku, name, description, brand, category, image_url, price_cents, stock_quantity)
WHERE NOT EXISTS (
    SELECT 1 FROM inventory WHERE inventory.sku = seed.sku
);
