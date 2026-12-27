import afterSalesEn from '@/features/after-sales/locales/en.json'
import afterSalesVi from '@/features/after-sales/locales/vi.json'
import authEn from '@/features/auth/locales/en.json'
import authVi from '@/features/auth/locales/vi.json'
import brandsEn from '@/features/brands/locales/en.json'
import brandsVi from '@/features/brands/locales/vi.json'
import categoriesEn from '@/features/categories/locales/en.json'
import categoriesVi from '@/features/categories/locales/vi.json'
import homeEn from '@/features/home/locales/en.json'
import homeVi from '@/features/home/locales/vi.json'
import inventoryEn from '@/features/inventory/locales/en.json'
import inventoryVi from '@/features/inventory/locales/vi.json'
import ordersEn from '@/features/orders/locales/en.json'
import ordersVi from '@/features/orders/locales/vi.json'
import productsEn from '@/features/products/locales/en.json'
import productsVi from '@/features/products/locales/vi.json'
import shopsEn from '@/features/shops/locales/en.json'
import shopsVi from '@/features/shops/locales/vi.json'
import variantOptionsEn from '@/features/variant-options/locales/en.json'
import variantOptionsVi from '@/features/variant-options/locales/vi.json'
import commonEn from '@/shared/locales/en/common.json'
import commonVi from '@/shared/locales/vi/common.json'
import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'

export type SupportedLanguage = 'en' | 'vi'

export const LANGUAGE_STORAGE_KEY = 'backoffice.language'

const resources = {
  en: {
    common: commonEn,
    auth: authEn,
    home: homeEn,
    inventory: inventoryEn,
    afterSales: afterSalesEn,
    orders: ordersEn,
    shops: shopsEn,
    products: productsEn,
    categories: categoriesEn,
    brands: brandsEn,
    variantOptions: variantOptionsEn,
  },
  vi: {
    common: commonVi,
    auth: authVi,
    home: homeVi,
    inventory: inventoryVi,
    afterSales: afterSalesVi,
    orders: ordersVi,
    shops: shopsVi,
    products: productsVi,
    categories: categoriesVi,
    brands: brandsVi,
    variantOptions: variantOptionsVi,
  },
} as const

export function getPreferredLanguage(
  storage: Pick<Storage, 'getItem'>,
): SupportedLanguage {
  try {
    return storage.getItem(LANGUAGE_STORAGE_KEY) === 'vi' ? 'vi' : 'en'
  } catch {
    return 'en'
  }
}

function readStoredLanguage(): SupportedLanguage {
  try {
    return getPreferredLanguage(window.localStorage)
  } catch {
    return 'en'
  }
}

function persistLanguage(language: string) {
  const supportedLanguage: SupportedLanguage = language === 'vi' ? 'vi' : 'en'

  document.documentElement.lang = supportedLanguage
  document.title = i18n.t('app.documentTitle', {
    lng: supportedLanguage,
    ns: 'common',
  })

  try {
    window.localStorage.setItem(LANGUAGE_STORAGE_KEY, supportedLanguage)
  } catch {
    // Language switching still works when browser storage is unavailable.
  }
}

i18n.on('languageChanged', persistLanguage)

void i18n.use(initReactI18next).init({
  resources,
  lng: readStoredLanguage(),
  fallbackLng: 'en',
  defaultNS: 'common',
  ns: [
    'common',
    'auth',
    'home',
    'inventory',
    'afterSales',
    'orders',
    'categories',
    'brands',
    'shops',
    'products',
    'variantOptions',
  ],
  interpolation: { escapeValue: false },
})

export default i18n
