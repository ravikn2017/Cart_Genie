import { useEffect, useMemo, useRef, useState } from 'react';
import { Button, TextField } from '@mui/material';
import ProductCard from '@/components/ProductCard';
import { getErrorMessage } from '@/services/httpClient';
import { listInventory } from '@/services/inventoryApi';
import type { InventoryItem } from '@/types/shop';
import styles from './catalog.module.css';

const PAGE_SIZE = 6;

/**
 * The product grid with search and category filters. The whole catalog is loaded
 * once, then filtered in the browser and shown a few products at a time.
 */
export default function CatalogPage() {
  const [items, setItems] = useState<InventoryItem[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [error, setError] = useState('');
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState('All');
  const [shown, setShown] = useState(PAGE_SIZE);
  // Marks the end of the grid. Reaching it shows more products.
  const sentinelRef = useRef<HTMLDivElement | null>(null);

  // Skip the update if the user leaves before the catalog arrives.
  useEffect(() => {
    let mounted = true;
    listInventory()
      .then((next) => {
        if (mounted) {
          setItems(next);
        }
      })
      .catch((err: unknown) => {
        if (mounted) {
          setError(getErrorMessage(err));
        }
      })
      .finally(() => {
        if (mounted) {
          setLoaded(true);
        }
      });
    return () => {
      mounted = false;
    };
  }, []);

  const categories = useMemo(() => {
    const names = new Set(items.map((item) => item.category).filter((value): value is string => Boolean(value)));
    return ['All', ...names];
  }, [items]);

  const visible = useMemo(() => items.filter((item) => {
    const haystack = `${item.name} ${item.sku} ${item.brand ?? ''} ${item.description ?? ''}`.toLowerCase();
    const matchesQuery = haystack.includes(query.trim().toLowerCase());
    const matchesCategory = category === 'All' || item.category === category;
    return matchesQuery && matchesCategory;
  }), [items, query, category]);

  const shownItems = visible.slice(0, shown);
  const hasMore = shown < visible.length;

  // A new search or category starts again from the first products.
  useEffect(() => {
    setShown(PAGE_SIZE);
  }, [query, category]);

  // Show more when the user scrolls to the end. They must scroll at least 80px
  // after each batch, so one scroll does not reveal the whole catalog.
  useEffect(() => {
    if (!hasMore) {
      return;
    }
    let armedAt = window.scrollY;
    const onScroll = () => {
      const node = sentinelRef.current;
      const y = window.scrollY;
      if (!node || y < armedAt + 80) {
        return;
      }
      if (node.getBoundingClientRect().top > window.innerHeight - 24) {
        return;
      }
      armedAt = y;
      setShown((count) => count + PAGE_SIZE);
    };
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => window.removeEventListener('scroll', onScroll);
  }, [hasMore, shown]);

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div>
          <p className={styles.kicker}>Catalog</p>
          <h1>The shop floor</h1>
        </div>
        <TextField
          label="Search"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          size="small"
        />
      </header>
      <div className={styles.filters}>
        {categories.map((name) => (
          <button
            key={name}
            type="button"
            className={name === category ? styles.filterOn : styles.filter}
            onClick={() => setCategory(name)}
          >
            {name}
          </button>
        ))}
      </div>
      {error ? <p className={styles.error}>{error}</p> : null}
      {!loaded && !error ? <p className={styles.empty}>Loading the shelf…</p> : null}
      {loaded && visible.length === 0 && !error ? <p className={styles.empty}>Nothing matches that search.</p> : null}
      <div className={styles.grid}>
        {shownItems.map((item) => (
          <ProductCard key={item.id} item={item} />
        ))}
      </div>
      {hasMore ? (
        <div ref={sentinelRef} className={styles.more}>
          <Button variant="outlined" onClick={() => setShown((count) => count + PAGE_SIZE)}>
            Show more
          </Button>
        </div>
      ) : null}
    </div>
  );
}
