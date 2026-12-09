import {
  ChevronRight,
  Clapperboard,
  House,
  MessageCircle,
  SquarePlay,
} from "lucide-react";
import {
  Avatar,
  AvatarFallback,
  Card,
  CardContent,
  Separator,
  Switch,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Settings.screen.css";

export default function Settings() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="px-6 pt-12 pb-28 min-h-screen">
          <h1 className="font-semibold text-4xl tracking-tight mb-6">
            Settings
          </h1>
          <Card className="mb-6 py-0 gap-0">
            <CardContent className="p-4">
              <div className="flex items-center gap-4">
                <Avatar>
                  <AvatarFallback className="bg-muted text-muted-foreground">
                    AK
                  </AvatarFallback>
                </Avatar>
                <div className="grow shrink min-w-0 basis-[0%]">
                  <p className="font-medium">Arjun Kapoor</p>
                  <p className="text-muted-foreground text-sm">
                    arjun.k@email.com
                  </p>
                </div>
                <ChevronRight className="text-muted-foreground size-5" />
              </div>
            </CardContent>
          </Card>
          <Card className="mb-4 py-0 gap-0">
            <CardContent className="p-0">
              <div className="flex px-4 justify-between items-center min-h-14">
                <span className="font-medium">Favorite teams</span>
                <div className="text-muted-foreground flex items-center gap-2">
                  <span className="text-sm">India</span>
                  <ChevronRight className="size-4" />
                </div>
              </div>
              <Separator />
              <div className="flex px-4 justify-between items-center min-h-14">
                <span className="font-medium">Favorite players</span>
                <div className="text-muted-foreground flex items-center gap-2">
                  <span className="text-sm">Virat Kohli</span>
                  <ChevronRight className="size-4" />
                </div>
              </div>
              <Separator />
              <div className="flex px-4 justify-between items-center min-h-14">
                <span className="font-medium">Notifications</span>
                <Switch defaultChecked />
              </div>
            </CardContent>
          </Card>
          <Card className="mb-4 py-0 gap-0">
            <CardContent className="p-0">
              <div className="flex px-4 justify-between items-center min-h-14">
                <span className="font-medium">Streaming quality</span>
                <div className="text-muted-foreground flex items-center gap-2">
                  <span className="text-sm">Auto HD</span>
                  <ChevronRight className="size-4" />
                </div>
              </div>
              <Separator />
              <div className="flex px-4 justify-between items-center min-h-14">
                <span className="font-medium">Data saver</span>
                <Switch defaultChecked={false} />
              </div>
              <Separator />
              <div className="flex px-4 justify-between items-center min-h-14">
                <span className="font-medium">Appearance</span>
                <div className="text-muted-foreground flex items-center gap-2">
                  <span className="text-sm">System</span>
                  <ChevronRight className="size-4" />
                </div>
              </div>
            </CardContent>
          </Card>
          <Card className="py-0 gap-0">
            <CardContent className="p-0">
              <div className="flex px-4 justify-between items-center min-h-14">
                <span className="font-medium">About</span>
                <div className="text-muted-foreground flex items-center gap-2">
                  <span className="text-sm">
                    CrickBro Premium · Version 2.4.1
                  </span>
                  <ChevronRight className="size-4" />
                </div>
              </div>
            </CardContent>
          </Card>
        </main>
        <nav
          aria-label="Main navigation"
          className="backdrop-blur-sm bg-background/80 border-x-border border-t border-t-border border-b-border flex fixed z-50 inset-x-0 bottom-0 pb-2"
        >
          <button
            aria-current="page"
            type="button"
            className="text-primary flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <House className="size-5" />
            <span className="text-xs">Home</span>
          </button>
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <Clapperboard className="size-5" />
            <span className="text-xs">Reels</span>
          </button>
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <MessageCircle className="size-5" />
            <span className="text-xs">AI Chat</span>
          </button>
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <SquarePlay className="size-5" />
            <span className="text-xs">Streaming</span>
          </button>
        </nav>
      </div>
    </div>
  );
}
