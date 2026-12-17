//! UI state models shared with Android Compose shell.

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum MenuRoute {
    MainMenu,
    NewGame,
    Gameplay,
    Paused,
    Settings,
}
