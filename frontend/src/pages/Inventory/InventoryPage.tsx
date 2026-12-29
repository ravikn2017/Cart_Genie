import { useCallback, useEffect, useRef, useState } from 'react';
import { Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, TextField } from '@mui/material';
import { createInventory, listInventoryPage, updateInventory } from '@/services/inventoryApi';
import { getErrorMessage } from '@/services/httpClient';
import type { InventoryItem } from '@/types/shop';
import { dollarsToCents, formatCents } from '@/utils/money';
import styles from './inventory.module.css';

/** The product form's values. Price and stock are text while the user types. */
interface Draft {
  /** Set when editing. Missing for a new product. */
  id?: string;
  sku: string;
  name: string;
  description: string;
  brand: string;
  category: string;
  imageUrl: string;
  price: string;
  stock: string;
}

const PAGE_SIZE = 4;

const emptyDraft = (): Draft => ({
  sku: '',
  name: '',
  description: '',
  brand: '',
  category: '',
  imageUrl: '',
  price: '',
  stock: '',
});

/** Where staff list, add, and edit products. The list loads a few at a time. */
export default function InventoryPage() {
  const [items, setItems] = useState<InventoryItem[]>([]);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [hasMore, setHasMore] = useState(true);
  const [loading, setLoading] = useState(true);
  // These are refs so that loadMore always reads their latest values.
  const offsetRef = useRef(0);
  // Holds the whole list if the API ignores paging and returns everything at once.
  const shelfRef = useRef<InventoryItem[] | null>(null);
  const sentinelRef = useRef<HTMLDivElement | null>(null);
  const loadingRef = useRef(false);

  // Load the next products, from the saved list if there is one or from the API.
  const loadMore = useCallback(async () => {
    if (loadingRef.current) {
      return;
    }
    const shelf = shelfRef.current;
    if (shelf) {
      const next = Math.min(offsetRef.current + PAGE_SIZE, shelf.length);
      offsetRef.current = next;
      setItems(shelf.slice(0, next));
      setHasMore(next < shelf.length);
      return;
    }

    loadingRef.current = true;
    setLoading(true);
    const start = offsetRef.current;
    try {
      const batch = await listInventoryPage(start, PAGE_SIZE);
      if (start === 0 && batch.length > PAGE_SIZE) {
        shelfRef.current = batch;
        offsetRef.current = PAGE_SIZE;
        setItems(batch.slice(0, PAGE_SIZE));
        setHasMore(batch.length > PAGE_SIZE);
        return;
      }
      offsetRef.current = start + batch.length;
      setItems((current) => (start === 0 ? batch : [...current, ...batch]));
      // A full page suggests there is more. A short page is the last one.
      setHasMore(batch.length === PAGE_SIZE);
      setError('');
    } catch (err) {
      setError(getErrorMessage(err));
      setHasMore(false);
    } finally {
      loadingRef.current = false;
      setLoading(false);
    }
  }, []);

  // Start the list again after a save.
  const reload = useCallback(async () => {
    shelfRef.current = null;
    offsetRef.current = 0;
    setHasMore(true);
    setItems([]);
    await loadMore();
  }, [loadMore]);

  useEffect(() => {
    void loadMore();
  }, [loadMore]);

  // Load more at the end of the list, with the same 80px rule as CatalogPage.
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
      void loadMore();
    };
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => window.removeEventListener('scroll', onScroll);
  }, [hasMore, loadMore, items.length]);

  // Check the form, then create or update the product. The SKU is sent only for a
  // new product, because it cannot change later.
  const save = async () => {
    if (!draft) {
      return;
    }
    const priceCents = dollarsToCents(draft.price);
    const stockQuantity = Number(draft.stock);
    if (priceCents === null || !Number.isInteger(stockQuantity) || stockQuantity < 0) {
      setError('Enter a price and a whole stock count.');
      return;
    }
    setBusy(true);
    setError('');
    try {
      const shared = {
        name: draft.name.trim(),
        description: draft.description.trim(),
        brand: draft.brand.trim(),
        category: draft.category.trim(),
        imageUrl: draft.imageUrl.trim(),
        priceCents,
        stockQuantity,
      };
      if (draft.id) {
        await updateInventory(draft.id, shared);
      } else {
        await createInventory({ sku: draft.sku.trim(), ...shared });
      }
      setDraft(null);
      await reload();
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div>
          <p className={styles.kicker}>Inventory</p>
          <h1>The shelf</h1>
        </div>
        <Button variant="contained" onClick={() => { setError(''); setDraft(emptyDraft()); }}>
          Add product
        </Button>
      </header>
      {error && !draft ? <Alert severity="error">{error}</Alert> : null}
      {loading && items.length === 0 ? <p className={styles.note}>Loading the shelf…</p> : null}
      <div className={styles.list}>
        {items.map((item) => (
          <article key={item.id} className={styles.row}>
            <div>
              <h2>{item.name}</h2>
              <p>{item.sku} · {formatCents(item.priceCents)} · {item.stockQuantity} in stock</p>
            </div>
            <Button
              variant="outlined"
              onClick={() => {
                setError('');
                setDraft({
                  id: item.id,
                  sku: item.sku,
                  name: item.name,
                  description: item.description ?? '',
                  brand: item.brand ?? '',
                  category: item.category ?? '',
                  imageUrl: item.imageUrl ?? '',
                  price: (item.priceCents / 100).toFixed(2),
                  stock: String(item.stockQuantity),
                });
              }}
            >
              Edit
            </Button>
          </article>
        ))}
      </div>
      {hasMore ? (
        <div ref={sentinelRef} className={styles.more}>
          <Button variant="outlined" onClick={() => void loadMore()} disabled={loading}>
            {loading ? 'Loading…' : 'Show more'}
          </Button>
        </div>
      ) : null}
      <Dialog open={draft !== null} onClose={() => setDraft(null)} fullWidth>
        <DialogTitle>{draft?.id ? 'Edit product' : 'New product'}</DialogTitle>
        <DialogContent className={styles.form}>
          {error && draft ? <Alert severity="error">{error}</Alert> : null}
          <TextField label="SKU" value={draft?.sku ?? ''} disabled={Boolean(draft?.id)} onChange={(event) => setDraft((current) => current && { ...current, sku: event.target.value })} />
          <TextField label="Name" value={draft?.name ?? ''} onChange={(event) => setDraft((current) => current && { ...current, name: event.target.value })} />
          <TextField label="Description" value={draft?.description ?? ''} onChange={(event) => setDraft((current) => current && { ...current, description: event.target.value })} />
          <TextField label="Brand" value={draft?.brand ?? ''} onChange={(event) => setDraft((current) => current && { ...current, brand: event.target.value })} />
          <TextField label="Category" value={draft?.category ?? ''} onChange={(event) => setDraft((current) => current && { ...current, category: event.target.value })} />
          <TextField label="Image URL" value={draft?.imageUrl ?? ''} onChange={(event) => setDraft((current) => current && { ...current, imageUrl: event.target.value })} />
          <TextField label="Price (USD)" value={draft?.price ?? ''} onChange={(event) => setDraft((current) => current && { ...current, price: event.target.value })} />
          <TextField label="Stock" value={draft?.stock ?? ''} onChange={(event) => setDraft((current) => current && { ...current, stock: event.target.value })} />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDraft(null)}>Close</Button>
          <Button variant="contained" onClick={() => void save()} disabled={busy}>
            {busy ? 'Saving…' : 'Save'}
          </Button>
        </DialogActions>
      </Dialog>
    </div>
  );
}
