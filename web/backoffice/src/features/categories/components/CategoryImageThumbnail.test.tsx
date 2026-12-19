import { CategoryImageThumbnail } from './CategoryImageThumbnail'
import i18n from '@/app/i18n'
import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'

const image = {
  id: '22222222-2222-4222-8222-222222222222',
  url: 'https://res.cloudinary.com/demo/image/upload/category.svg',
  thumbnailUrl:
    'https://res.cloudinary.com/demo/image/upload/c_limit,h_96,w_96/category.svg',
  previewUrl:
    'https://res.cloudinary.com/demo/image/upload/c_limit,h_480,w_480/category.svg',
}

afterEach(cleanup)

beforeEach(async () => {
  await i18n.changeLanguage('en')
})

describe('CategoryImageThumbnail', () => {
  it('renders the public thumbnail snapshot without fetching Media metadata', () => {
    render(<CategoryImageThumbnail image={image} />)

    expect(
      screen.getByRole('img', { name: 'Category thumbnail' }),
    ).toHaveAttribute('src', image.thumbnailUrl)
    expect(screen.getByRole('img', { name: 'Category thumbnail' })).toHaveClass(
      'object-cover',
    )
  })

  it('keeps the fixed placeholder when no image is assigned', () => {
    render(<CategoryImageThumbnail />)

    expect(
      screen.getByRole('img', { name: 'No image selected' }),
    ).toBeInTheDocument()
    expect(screen.queryByText('No image selected')).not.toBeInTheDocument()
  })
})
