import { useEffect, useState } from "react";
import { matchPath, NavLink, Outlet, useLocation } from "react-router-dom";
import {
  AppBar, Badge, Box, Collapse, Drawer, IconButton, List, ListItemButton, ListItemIcon, ListItemText, Menu, MenuItem, TextField,
  Toolbar, Typography, useMediaQuery,
} from "@mui/material";
import { useTheme } from "@mui/material/styles";
import AccountCircleIcon from "@mui/icons-material/AccountCircle";
import AssessmentIcon from "@mui/icons-material/AssessmentOutlined";
import CategoryIcon from "@mui/icons-material/CategoryOutlined";
import DarkModeIcon from "@mui/icons-material/DarkModeOutlined";
import EventIcon from "@mui/icons-material/EventOutlined";
import ExpandLessIcon from "@mui/icons-material/ExpandLess";
import ExpandMoreIcon from "@mui/icons-material/ExpandMore";
import FactoryIcon from "@mui/icons-material/PrecisionManufacturingOutlined";
import MenuIcon from "@mui/icons-material/Menu";
import NotificationsIcon from "@mui/icons-material/NotificationsNone";
import PaymentsIcon from "@mui/icons-material/PaymentsOutlined";
import SettingsIcon from "@mui/icons-material/SettingsOutlined";
import ShippingIcon from "@mui/icons-material/LocalShippingOutlined";
import SunIcon from "@mui/icons-material/WbSunny";
import VerifiedIcon from "@mui/icons-material/VerifiedUserOutlined";
import WarehouseIcon from "@mui/icons-material/WarehouseOutlined";
import { notificationsApi } from "../features/notifications/api";
import { visibleNav, type NavItem } from "../lib/navigation";
import { supabase } from "../lib/supabaseClient";
import { useAuthStore } from "../store/authStore";
import { useThemeStore } from "../store/themeStore";

const DRAWER_WIDTH = 240;

const GROUP_ICONS: Record<string, typeof SunIcon> = {
  Planning: EventIcon,
  "Work Orders": FactoryIcon,
  "Items & BOM": CategoryIcon,
  Warehouse: WarehouseIcon,
  Procurement: ShippingIcon,
  Quality: VerifiedIcon,
  Costing: PaymentsIcon,
  Reports: AssessmentIcon,
  Admin: SettingsIcon,
};

/** The selected page gets a soft fill and a gold bar. */
const linkSx = {
  borderRadius: 1,
  mx: 1,
  "&.active": { bgcolor: "action.selected", fontWeight: 600, boxShadow: (t: { palette: { secondary: { main: string } } }) => `inset 3px 0 0 ${t.palette.secondary.main}` },
};

export default function AppLayout() {
  const profile = useAuthStore((s) => s.profile);
  const hasPermission = useAuthStore((s) => s.hasPermission);
  const hasOrgWide = useAuthStore((s) => s.hasOrgWide);
  const clear = useAuthStore((s) => s.clear);
  const toggleTheme = useThemeStore((s) => s.toggle);
  const theme = useTheme();
  const narrow = useMediaQuery(theme.breakpoints.down("md"));
  const { pathname } = useLocation();
  const [anchor, setAnchor] = useState<HTMLElement | null>(null);
  const [unread, setUnread] = useState(0);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [toggled, setToggled] = useState<Record<string, boolean>>({});
  const [query, setQuery] = useState("");
  const canViewNotif = hasPermission("NOTIF_VIEW");

  const needle = query.trim().toLowerCase();
  const groups = visibleNav(hasPermission, hasOrgWide)
    .map((g) => ({ ...g, items: g.items.filter((i) => i.label.toLowerCase().includes(needle)) }))
    .filter((g) => g.items.length > 0);

  useEffect(() => {
    if (!canViewNotif) return;
    let cancelled = false;
    void notificationsApi.unreadCount()
      .then((count) => {
        if (!cancelled) setUnread(count);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [canViewNotif]);

  const logout = async () => {
    setAnchor(null);
    await supabase.auth.signOut();
    clear();
  };

  const link = (i: NavItem, indent: boolean) => (
    <ListItemButton
      key={i.path}
      component={NavLink}
      to={i.path}
      end={i.path === "/"}
      onClick={() => {
        setDrawerOpen(false);
        setQuery("");
      }}
      sx={{ ...linkSx, pl: indent ? 6 : 2 }}
    >
      <ListItemText primary={i.label} />
    </ListItemButton>
  );

  const menu = (
    <Box component="nav" aria-label="Main">
      <Toolbar />
      <Box sx={{ p: 1.5 }}>
        <TextField
          size="small"
          fullWidth
          placeholder="Find a page"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          slotProps={{ htmlInput: { "aria-label": "Find a page" } }}
        />
      </Box>
      {groups.length === 0 && <Typography variant="body2" color="text.secondary" sx={{ px: 3 }}>No page found</Typography>}
      <List dense disablePadding sx={{ pb: 2 }}>
        {groups.map((g) => {
          if (g.label === "Home") return g.items.map((i) => link(i, false));
          const current = g.items.some((i) => matchPath({ path: i.path, end: false }, pathname));
          const open = needle !== "" || (toggled[g.label] ?? current);
          const Icon = GROUP_ICONS[g.label] ?? SettingsIcon;
          return (
            <Box key={g.label}>
              <ListItemButton aria-expanded={open} onClick={() => setToggled({ ...toggled, [g.label]: !open })} sx={{ borderRadius: 1, mx: 1 }}>
                <ListItemIcon sx={{ minWidth: 32 }}><Icon fontSize="small" /></ListItemIcon>
                <ListItemText primary={g.label} />
                {open ? <ExpandLessIcon fontSize="small" /> : <ExpandMoreIcon fontSize="small" />}
              </ListItemButton>
              <Collapse in={open} unmountOnExit>
                {g.items.map((i) => link(i, true))}
              </Collapse>
            </Box>
          );
        })}
      </List>
    </Box>
  );

  return (
    <Box sx={{ display: "flex", minHeight: "100vh" }}>
      <AppBar
        position="fixed"
        elevation={0}
        color="inherit"
        sx={{ zIndex: (t) => t.zIndex.drawer + 1, bgcolor: "background.paper", borderBottom: 1, borderColor: "divider" }}
      >
        <Toolbar sx={{ gap: 0.5 }}>
          {narrow && (
            <IconButton color="inherit" edge="start" aria-label="Open menu" onClick={() => setDrawerOpen(!drawerOpen)}>
              <MenuIcon />
            </IconButton>
          )}
          <SunIcon sx={{ color: "secondary.main", mr: 0.5 }} />
          <Typography variant="h6" noWrap sx={{ flexGrow: 1 }}>Surya Boga Nusantara</Typography>
          <Typography variant="body2" color="text.secondary" noWrap sx={{ mr: 1, display: { xs: "none", sm: "block" } }}>{profile?.fullName}</Typography>
          {canViewNotif && (
            <IconButton component={NavLink} to="/notifications" color="inherit" aria-label="Notifications">
              <Badge badgeContent={unread} color="error">
                <NotificationsIcon />
              </Badge>
            </IconButton>
          )}
          <IconButton color="inherit" aria-label="Toggle theme" onClick={toggleTheme}><DarkModeIcon /></IconButton>
          <IconButton color="inherit" aria-label="Account menu" onClick={(e) => setAnchor(e.currentTarget)}><AccountCircleIcon /></IconButton>
          <Menu anchorEl={anchor} open={Boolean(anchor)} onClose={() => setAnchor(null)}>
            <MenuItem onClick={logout}>Log out</MenuItem>
          </Menu>
        </Toolbar>
      </AppBar>
      <Drawer
        variant={narrow ? "temporary" : "permanent"}
        open={narrow ? drawerOpen : true}
        onClose={() => setDrawerOpen(false)}
        sx={{ width: narrow ? 0 : DRAWER_WIDTH, flexShrink: 0, "& .MuiDrawer-paper": { width: DRAWER_WIDTH, boxSizing: "border-box" } }}
      >
        {menu}
      </Drawer>
      <Box component="main" sx={{ flexGrow: 1, minWidth: 0, p: { xs: 2, md: 3 } }}>
        <Toolbar />
        <Outlet />
      </Box>
    </Box>
  );
}
