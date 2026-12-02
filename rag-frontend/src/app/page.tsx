import AuthGate from "@/components/AuthGate";
import ChatPanel from "@/components/ChatPanel";

export default function Home() {
  return (
    <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col px-6 pt-8">
      <AuthGate>
        <ChatPanel />
      </AuthGate>
    </main>
  );
}
