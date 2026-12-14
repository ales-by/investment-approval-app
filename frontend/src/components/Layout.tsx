import { Link, NavLink, Outlet, useLoaderData, useNavigate, useNavigation } from 'react-router'
import { logout } from '../api/client'
import type { User } from '../api/types'
import { label } from '../format'

export default function Layout() {
  const me = useLoaderData<User>()
  const navigate = useNavigate()
  const loading = useNavigation().state !== 'idle'

  return (
    <>
      <header className="topbar">
        <Link to="/" className="brand">
          Investment Approval
        </Link>
        <nav aria-label="Main">
          {me.role === 'APPROVER' ? (
            <>
              <NavLink to="/queue">Awaiting my decision</NavLink>
              <NavLink to="/applications" end>
                All applications
              </NavLink>
            </>
          ) : (
            <>
              <NavLink to="/applications" end>
                My applications
              </NavLink>
              <NavLink to="/applications/new">New application</NavLink>
            </>
          )}
        </nav>
        <p className="user">
          {me.username} <span className="muted">{label(me.role)}</span>
        </p>
        <button
          type="button"
          onClick={() => {
            logout()
            navigate('/login')
          }}
        >
          Log out
        </button>
      </header>
      {loading && (
        <div className="progress" role="status">
          <span className="visually-hidden">Loading…</span>
        </div>
      )}
      <main>
        <Outlet context={me} />
      </main>
    </>
  )
}
