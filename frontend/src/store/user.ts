import { defineStore } from 'pinia'
import { ref } from 'vue'
import { authApi } from '../api'

export const useUserStore = defineStore('user', () => {
  const token = ref(localStorage.getItem('token') || '')
  const userInfo = ref<any>(null)
  const isLoggedIn = ref(false)

  async function login(username: string, password: string) {
    const res: any = await authApi.login({ username, password })
    token.value = res.token
    userInfo.value = {
      userId: res.userId,
      username: res.username,
      realName: res.realName,
      tenantId: res.tenantId,
      roles: res.roles
    }
    isLoggedIn.value = true
    localStorage.setItem('token', res.token)
    return res
  }

  async function checkAuth() {
    try {
      const res: any = await authApi.check()
      if (res.loggedIn) {
        isLoggedIn.value = true
        userInfo.value = {
          userId: res.userId,
          username: res.username,
          tenantId: res.tenantId,
          roles: res.roles
        }
        return true
      }
    } catch (e) {
      // ignore
    }
    logout()
    return false
  }

  function logout() {
    token.value = ''
    userInfo.value = null
    isLoggedIn.value = false
    localStorage.removeItem('token')
  }

  return {
    token,
    userInfo,
    isLoggedIn,
    login,
    checkAuth,
    logout
  }
})