import {
  Clapperboard,
  Ellipsis,
  Heart,
  House,
  MessageCircle,
  Search,
  Share2,
  SquarePlay,
} from "lucide-react";
import {
  Button,
  ButtonIcon,
  Tabs,
  TabsList,
  TabsTrigger,
} from "@/components/flowcn";

import "./bd204343-774b-4b09-b076-7c2eb61dd304.css";
import "./Reels.screen.css";

export default function Reels() {
  return (
    <div data-appearance="light">
      <div className="bg-background text-foreground w-full h-fit h-fit min-h-screen w-screen min-w-screen max-w-screen overflow-visible">
        <main className="flex px-4 pb-4 flex-col gap-4">
          <div className="flex pt-3 justify-between items-center gap-2">
            <Button size="icon" variant="ghost" aria-label="Search">
              <ButtonIcon icon={Search} className="size-5" />
            </Button>
            <h1 className="font-semibold text-3xl grow shrink basis-[0%]">
              Reels
            </h1>
            <Button size="icon" variant="ghost" aria-label="More actions">
              <ButtonIcon icon={Ellipsis} className="size-5" />
            </Button>
          </div>
          <Tabs defaultValue="for-you">
            <TabsList className="justify-start w-full">
              <TabsTrigger value="for-you">For You</TabsTrigger>
              <TabsTrigger value="following">Following</TabsTrigger>
              <TabsTrigger value="trending">Trending</TabsTrigger>
            </TabsList>
          </Tabs>
          <div className="rounded-lg bg-muted relative aspect-[3/4] overflow-hidden">
            <img
              alt="Batsman hitting a ball"
              data-authorname="Yogendra Singh"
              data-authorurl="https://unsplash.com/@yogendras31"
              data-blurhash="LpLN-;Rj.8xs_4aet7flbcWBIUof"
              data-photoid="dE3exzmYlKc"
              src="https://images.unsplash.com/photo-1593341646782-e0b495cff86d?crop=entropy&cs=tinysrgb&fit=max&fm=jpg&ixid=M3w3ODc2NDd8MHwxfHNlYXJjaHwxfHxjcmlja2V0JTIwYmF0c21hbiUyMGJhdHRpbmclMjBhY3Rpb258ZW58MXwxfHx8MTc5NjY2MDgzMXww&ixlib=rb-4.1.0&q=80&w=1080"
              className="size-full object-cover"
            />
            <div className="bg-linear-to-t from-black/70 via-black/30 to-transparent absolute inset-x-0 bottom-0 h-40" />
            <div className="flex absolute inset-x-0 bottom-0 p-4 justify-between items-end gap-4">
              <div className="text-white flex pr-2 flex-col gap-2 min-w-0">
                <p className="text-sm">Rohit Sharma · 0:18</p>
                <p className="font-semibold text-lg">
                  That pull shot. That sound.
                </p>
                <p className="text-white/80 text-xs">IND v AUS · 2nd ODI</p>
              </div>
              <div className="text-white flex flex-col items-center shrink-0 gap-4">
                <div className="flex flex-col items-center gap-1">
                  <Heart className="size-6" />
                  <span className="text-xs">18.4K</span>
                </div>
                <div className="flex flex-col items-center gap-1">
                  <MessageCircle className="size-6" />
                  <span className="text-xs">642</span>
                </div>
                <div className="flex flex-col items-center gap-1">
                  <Share2 className="size-6" />
                  <span className="text-xs">1.2K</span>
                </div>
              </div>
            </div>
          </div>
          <div className="border-t flex py-3 justify-between items-center">
            <p className="font-medium">Best yorkers of the night</p>
            <p className="text-muted-foreground text-sm">1.2M views</p>
          </div>
        </main>
        <nav
          aria-label="Main navigation"
          className="backdrop-blur-sm bg-background/80 border-x-border border-t border-t-border border-b-border flex fixed z-50 inset-x-0 bottom-0 pb-2"
        >
          <button
            type="button"
            className="text-muted-foreground flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
          >
            <House className="size-5" />
            <span className="text-xs">Home</span>
          </button>
          <button
            aria-current="page"
            type="button"
            className="text-primary flex py-2 flex-col justify-center items-center grow shrink gap-1 min-h-16 basis-[0%]"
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
