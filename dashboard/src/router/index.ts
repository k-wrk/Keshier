import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/useAuthStore'

const router = createRouter({
  history: createWebHistory('/admin/'),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/features/auth/views/LoginView.vue'),
      meta: { public: true, title: 'Sign in' },
    },
    {
      path: '/',
      name: 'overview',
      component: () => import('@/features/overview/views/OverviewView.vue'),
      meta: { title: 'Overview' },
    },
    {
      path: '/products',
      name: 'products',
      component: () => import('@/features/products/views/ProductsView.vue'),
      meta: { title: 'Products & Plans' },
    },
    {
      path: '/products/:productKey',
      name: 'product-detail',
      component: () => import('@/features/products/views/ProductDetailView.vue'),
      meta: { title: 'Product Catalog' },
    },
    {
      path: '/providers',
      name: 'providers',
      component: () => import('@/features/providers/views/ProviderAccountsView.vue'),
      meta: { title: 'Provider Accounts' },
    },
    {
      path: '/customers',
      name: 'customers',
      component: () => import('@/features/customers/views/CustomersView.vue'),
      meta: { title: 'Customers' },
    },
    {
      path: '/customers/:customerId',
      name: 'customer-detail',
      component: () => import('@/features/customers/views/CustomerDetailView.vue'),
      meta: { title: 'Customer Detail' },
    },
    {
      path: '/subscriptions',
      name: 'subscriptions',
      component: () => import('@/features/subscriptions/views/SubscriptionsView.vue'),
      meta: { title: 'Subscriptions' },
    },
    {
      path: '/webhooks',
      name: 'webhooks',
      component: () => import('@/features/webhooks/views/WebhooksView.vue'),
      meta: { title: 'Webhooks' },
    },
    {
      path: '/:pathMatch(.*)*',
      redirect: { name: 'overview' },
    },
  ],
})

router.beforeEach(async (to) => {
  const authStore = useAuthStore()
  if (!authStore.initialized) {
    await authStore.hydrate()
  }

  if (to.meta.public) {
    if (authStore.isAuthenticated) {
      return { name: 'overview' }
    }
    return true
  }

  if (!authStore.isAuthenticated) {
    return { name: 'login' }
  }

  return true
})

export default router
