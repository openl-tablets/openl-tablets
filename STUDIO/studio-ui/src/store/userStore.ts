import { create } from 'zustand'
import { apiCall } from '../services'
import { UserProfile } from '../types/user'

interface UserStore {
    userProfile?: UserProfile | undefined
    isLoggedIn: boolean
    fetchUserProfile: () => Promise<void>
}

export const useUserStore = create<UserStore>((set) => ({
    userProfile: undefined,
    isLoggedIn: false,
    /**
     * Reads the profile of the user, who is signed in once it is read.
     *
     * A read that failed is reported by the request itself, and what is known of the user stays as it was.
     */
    fetchUserProfile: async () => {
        const userProfile: UserProfile | undefined = await apiCall('/users/profile')
        if (userProfile) {
            set({ userProfile, isLoggedIn: true })
        }
    }
}))
