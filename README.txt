HavenKits - build & install (Paper 1.21+, Java 21)

1. Install Java 21 and Maven (or open the folder in IntelliJ and run "mvn package").
2. In this folder run:   mvn clean package
3. Copy target/HavenKits.jar into your server's plugins/ folder and restart.

Every kit automatically gets its own command: a kit named "starter" is claimed with /starter.

Player commands
  /<kitname>            claim that kit (e.g. /haven)
  /kit <name>           same thing
  /kit  or  /kits       open the kit menu
  /kit list             list kits

Admin commands (havenkits.admin)
  /kit create <name>    create a kit, creates /<name>, opens the editor
  /kit edit <name>      edit items, cooldown and claim-once in a GUI (closing saves)
  /kit delete <name>    delete the kit and its /<name> command
  /kit reset <player> <kit>   reset a player's cooldown
  /kit reload           reload config.yml

Permissions
  havenkits.<kitname>  REQUIRED to claim that kit (e.g. havenkits.haven). Ops have it automatically.
  havenkits.use     (default: everyone)
  havenkits.bypass  (default: op) ignore cooldowns
  havenkits.admin   (default: op)

Notes
  - Kit names can't be a name another plugin/vanilla already uses (e.g. "give", "spawn").
  - "create, edit, delete, reset, reload, list, use, admin, bypass" are reserved.
