-- Demo reviews, so refund chats can be tried against different product records.
-- Clean record: LAPTOP, MUG, LAMP, NOTEBOOK, CLOCK, MOUSE.
-- Repeated fault: HEADPHONES (Bluetooth), MONITOR (scratches), SPEAKER (Wi-Fi), CHAIR (wobble), BOTTLE (leak).
-- Mixed: KEYBOARD, DESK, TABLET, CAMERA, PEN, BOOKS, PLANT.

-- These people exist only to own reviews. The password value is not a BCrypt hash, so no password
-- can match it. They get no wallet.
INSERT INTO users (email, password_hash, name, role)
VALUES
    ('reviewer.anita@example.com', 'no-login', 'Anita Rao', 'CUSTOMER'),
    ('reviewer.ben@example.com', 'no-login', 'Ben Carter', 'CUSTOMER'),
    ('reviewer.chloe@example.com', 'no-login', 'Chloe Martin', 'CUSTOMER'),
    ('reviewer.dev@example.com', 'no-login', 'Dev Patel', 'CUSTOMER'),
    ('reviewer.elena@example.com', 'no-login', 'Elena Rossi', 'CUSTOMER'),
    ('reviewer.farid@example.com', 'no-login', 'Farid Khan', 'CUSTOMER'),
    ('reviewer.grace@example.com', 'no-login', 'Grace Liu', 'CUSTOMER'),
    ('reviewer.hugo@example.com', 'no-login', 'Hugo Meyer', 'CUSTOMER')
ON CONFLICT (email) DO NOTHING;

INSERT INTO product_reviews (user_id, inventory_id, rating, comment, created_at)
SELECT
    users.id,
    inventory.id,
    seed.rating,
    seed.comment,
    -- Spread the time of day so the reviews do not all share one clock time.
    NOW() - make_interval(days => seed.days_ago, mins => (seed.days_ago * 37) % 720)
FROM (
    VALUES
        -- Clean record
        ('LAPTOP', 'anita', 5, 96, 'Four months in and it still feels new. Battery gets me through a full workday.'),
        ('LAPTOP', 'ben', 5, 71, 'Fast, silent, and the screen is lovely. No complaints at all.'),
        ('LAPTOP', 'dev', 5, 48, 'Came well packed and set up in ten minutes. I use it for coding all day and it never gets hot.'),
        ('LAPTOP', 'elena', 4, 33, 'Great machine. Only wish it had one more USB port.'),
        ('LAPTOP', 'grace', 5, 12, 'Bought a second one for my sister. That says enough.'),
        ('MUG', 'ben', 5, 88, 'Good weight, keeps coffee warm longer than my old one.'),
        ('MUG', 'chloe', 5, 60, 'Dishwasher every day for two months and not a mark on it.'),
        ('MUG', 'farid', 5, 41, 'Lovely glaze and a comfortable handle.'),
        ('MUG', 'hugo', 4, 19, 'Nice mug. A bit smaller than I pictured but very well made.'),
        ('LAMP', 'anita', 5, 82, 'Warm light, solid base. Looks more expensive than it was.'),
        ('LAMP', 'dev', 5, 55, 'Exactly what my desk needed. The arm stays where you put it.'),
        ('LAMP', 'elena', 4, 37, 'Beautiful lamp. The cord could be a little longer.'),
        ('LAMP', 'grace', 5, 15, 'On every evening since October, no flicker.'),
        ('NOTEBOOK', 'chloe', 5, 77, 'Paper is thick enough for my fountain pen. No bleed through.'),
        ('NOTEBOOK', 'farid', 5, 46, 'Lies flat, which is all I ask from a notebook.'),
        ('NOTEBOOK', 'hugo', 4, 28, 'Good quality. Would love a dotted version.'),
        ('NOTEBOOK', 'anita', 5, 9, 'On my third one now.'),
        ('CLOCK', 'ben', 5, 90, 'Properly quiet. I keep it next to the bed.'),
        ('CLOCK', 'elena', 5, 52, 'Simple, readable, keeps good time.'),
        ('CLOCK', 'grace', 4, 24, 'Love the look. Setting the alarm took me a minute to figure out.'),
        ('CLOCK', 'hugo', 5, 11, 'Bought as a gift and he uses it daily.'),
        ('MOUSE', 'chloe', 5, 66, 'Fits my hand well and the battery lasts for ages.'),
        ('MOUSE', 'dev', 4, 39, 'Smooth and reliable. The clicks are slightly loud in a quiet office.'),
        ('MOUSE', 'farid', 5, 17, 'Plugged in the receiver and it just worked.'),

        -- Repeated fault
        ('HEADPHONES', 'anita', 2, 74, 'Sound is great but Bluetooth keeps dropping, even with my phone right next to me.'),
        ('HEADPHONES', 'ben', 4, 58, 'Very comfortable and the noise cancelling is good. Lost the connection once or twice.'),
        ('HEADPHONES', 'chloe', 1, 43, 'Stopped pairing after three weeks. Tried a reset, tried another phone, nothing.'),
        ('HEADPHONES', 'elena', 5, 30, 'I only use them with the cable and they sound fantastic.'),
        ('HEADPHONES', 'hugo', 2, 14, 'Bluetooth cuts out on every call. Shame, because they are comfortable.'),
        ('MONITOR', 'ben', 2, 69, 'Good picture, but the panel had two scratches near the corner straight out of the box.'),
        ('MONITOR', 'dev', 4, 50, 'Sharp text and plenty of space. The stand is basic.'),
        ('MONITOR', 'elena', 3, 35, 'Mine arrived with a scuffed screen. You stop noticing it, but at this price it should not happen.'),
        ('MONITOR', 'farid', 5, 26, 'Arrived in perfect shape, colours are excellent.'),
        ('MONITOR', 'grace', 2, 10, 'Scratch across the lower left. The box had almost no padding.'),
        ('SPEAKER', 'anita', 2, 63, 'Drops off the Wi-Fi every few days and needs to be unplugged.'),
        ('SPEAKER', 'chloe', 4, 45, 'Big sound for the size. Setup took a couple of tries.'),
        ('SPEAKER', 'farid', 2, 29, 'Keeps losing the network in the middle of a song.'),
        ('SPEAKER', 'hugo', 5, 13, 'Lovely in a small kitchen. No trouble so far.'),
        ('CHAIR', 'ben', 2, 80, 'Started to wobble after a month. I tightened every bolt and it came back.'),
        ('CHAIR', 'dev', 4, 57, 'Comfortable and looks great with a wooden desk.'),
        ('CHAIR', 'elena', 2, 31, 'One leg is slightly short so it rocks. Annoying for the price.'),
        ('CHAIR', 'grace', 5, 18, 'Took fifteen minutes to put together. Very happy with it.'),
        ('BOTTLE', 'chloe', 2, 64, 'Leaks from the lid if it tips over. Soaked my bag.'),
        ('BOTTLE', 'farid', 4, 42, 'Keeps water cold all day. Just keep it upright.'),
        ('BOTTLE', 'hugo', 2, 27, 'The seal does not sit right, so it drips.'),
        ('BOTTLE', 'anita', 5, 8, 'Ice was still there after a whole afternoon outside.'),

        -- Mixed
        ('KEYBOARD', 'dev', 5, 59, 'Great typing feel. My colleagues can hear it, but I love it.'),
        ('KEYBOARD', 'grace', 4, 34, 'Solid board. Took a week to get used to the height.'),
        ('KEYBOARD', 'hugo', 3, 16, 'Decent, though the space bar rattles a bit.'),
        ('DESK', 'anita', 5, 86, 'Goes up and down smoothly and stays steady at standing height.'),
        ('DESK', 'chloe', 4, 53, 'Very good desk. Get a second person to help with assembly.'),
        ('DESK', 'farid', 3, 32, 'Works fine, but there was a small chip on the back edge.'),
        ('DESK', 'grace', 5, 20, 'My back is thanking me.'),
        ('TABLET', 'ben', 5, 70, 'Perfect for notes and reading in bed.'),
        ('TABLET', 'elena', 4, 47, 'Lovely screen. The pencil costs extra, so plan for that.'),
        ('TABLET', 'hugo', 3, 25, 'Good tablet, but the battery drains faster than I expected.'),
        ('TABLET', 'dev', 5, 7, 'Quick and light. The kids have taken it over.'),
        ('CAMERA', 'anita', 5, 61, 'So much fun at parties. Everyone wants a print.'),
        ('CAMERA', 'chloe', 4, 40, 'Cute photos. The film gets expensive though.'),
        ('CAMERA', 'farid', 3, 23, 'Indoor shots come out dark unless you stand close.'),
        ('CAMERA', 'grace', 5, 6, 'My daughter has filled a whole wall with pictures.'),
        ('PEN', 'ben', 5, 65, 'Writes beautifully and feels solid.'),
        ('PEN', 'dev', 3, 38, 'Nice looking, but the nib was scratchy for the first week.'),
        ('PEN', 'elena', 4, 21, 'The brass is ageing nicely. A bit heavy for long letters.'),
        ('BOOKS', 'chloe', 5, 54, 'Gorgeous covers, and I have actually read two of them.'),
        ('BOOKS', 'grace', 4, 36, 'Pretty set. The print is on the small side.'),
        ('BOOKS', 'hugo', 3, 22, 'One corner was bent in the post. Fine otherwise.'),
        ('PLANT', 'anita', 5, 49, 'Still thriving, and I forget to water it all the time.'),
        ('PLANT', 'elena', 3, 29, 'Healthy plant but the pot had a hairline crack.'),
        ('PLANT', 'farid', 4, 13, 'Smaller than the photo, already growing new leaves.')
) AS seed (sku, reviewer, rating, days_ago, comment)
JOIN inventory ON inventory.sku = seed.sku
JOIN users ON users.email = 'reviewer.' || seed.reviewer || '@example.com'
ON CONFLICT (user_id, inventory_id) DO NOTHING;
