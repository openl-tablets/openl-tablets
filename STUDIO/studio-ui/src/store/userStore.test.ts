import { apiCall } from '../services'
import type { UserProfile } from '../types/user'
import { useUserStore } from './userStore'

vi.mock('../services', () => ({ apiCall: vi.fn() }))

const profile = { username: 'jdoe', displayName: 'John Doe' } as UserProfile

describe('userStore', () => {
    beforeEach(() => {
        vi.clearAllMocks()
        useUserStore.setState({ userProfile: undefined, isLoggedIn: false })
    })

    it('signs the user in with the profile read in one request', async () => {
        vi.mocked(apiCall).mockResolvedValue(profile)

        await useUserStore.getState().fetchUserProfile()

        expect(apiCall).toHaveBeenCalledExactlyOnceWith('/users/profile')
        expect(useUserStore.getState()).toMatchObject({ userProfile: profile, isLoggedIn: true })
    })

    it('stays signed out while the profile cannot be read', async () => {
        // A failed request answers nothing: it has reported the failure itself.
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await useUserStore.getState().fetchUserProfile()

        expect(useUserStore.getState()).toMatchObject({ userProfile: undefined, isLoggedIn: false })
    })

    it('keeps the profile it has when reading it again fails', async () => {
        useUserStore.setState({ userProfile: profile, isLoggedIn: true })
        vi.mocked(apiCall).mockResolvedValue(undefined)

        await useUserStore.getState().fetchUserProfile()

        expect(useUserStore.getState()).toMatchObject({ userProfile: profile, isLoggedIn: true })
    })
})
