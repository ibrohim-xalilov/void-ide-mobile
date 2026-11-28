package uz.alien.voidide.projects

/** A file operation [ProjectStore] refuses: [reason] for the app to say in words, about [path]. */
class ProjectException(val reason: Reason, val path: String) : IllegalArgumentException("$reason: $path") {
    enum class Reason {
        /** A file or folder of that name is there already. */
        AlreadyExists,
        /** Empty, or a path where a name was expected, or "..". */
        InvalidName,
        /** The path would leave the project's folder. */
        OutsideProject,
        RenameFailed,
        /** The project's own folder cannot be deleted as a path. */
        ProjectFolder,
    }
}
