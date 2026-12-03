import { ref } from 'vue'
import {
  createProduct,
  fetchProducts,
  updateProduct,
  type Product,
} from '../services/productService'

export function useProducts() {
  const products = ref<Product[]>([])
  const isLoading = ref(false)
  const error = ref<string | null>(null)

  async function load() {
    isLoading.value = true
    error.value = null
    try {
      products.value = await fetchProducts()
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'Failed to load products'
    } finally {
      isLoading.value = false
    }
  }

  async function create(key: string, name: string) {
    const created = await createProduct({ key, name })
    products.value = [...products.value, created].sort((a, b) => a.key.localeCompare(b.key))
    return created
  }

  async function toggleActive(product: Product) {
    const updated = await updateProduct(product.key, { active: !product.active })
    products.value = products.value.map((p) => (p.key === product.key ? updated : p))
    return updated
  }

  return { products, isLoading, error, load, create, toggleActive }
}
